package com.gbros.tabslite.data.sync

import com.gbros.tabslite.data.AccountRepository
import com.gbros.tabslite.data.DataAccess
import com.gbros.tabslite.utilities.AccessDeniedException
import com.gbros.tabslite.utilities.AppLog
import com.gbros.tabslite.utilities.ErrorReports
import com.gbros.tabslite.utilities.TAG
import com.gbros.tabslite.utilities.TabsBackend
import kotlin.concurrent.atomics.AtomicReference
import kotlin.concurrent.atomics.ExperimentalAtomicApi
import kotlin.concurrent.atomics.update
import kotlin.time.Clock
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeout

/**
 * Shares Tabs Lite Pro subscribers' playlists, and loads playlists shared by others. A playlist is
 * shared through its synced document (`playlists/{id}`, see [RemotePlaylists]), in one of two ways:
 * - with a link anyone can open: its visibility is [RemotePlaylists.LINK], so the link always shows
 *   the current playlist
 * - with specific people ([SharingRules]): an invite link adds whoever opens it to its `members`,
 *   and they can then join the owner's private tabs in it, which list the playlist in their
 *   `shared_via`. That's kept in step here after each sync, so tabs added later are shared too.
 *
 * The account's shared playlists are found from its own playlist documents, so every signed-in
 * device knows which playlists are shared without storing anything locally. Favorites can't be
 * shared. Owned by [com.gbros.tabslite.data.PlaylistRepository].
 */
@OptIn(ExperimentalAtomicApi::class)
class PlaylistSharing(
    private val dataAccess: DataAccess,
    private val account: AccountRepository,
    private val store: RemotePlaylistStore,
    private val backend: TabsBackend,
    private val scope: CoroutineScope,
    private val clock: Clock = Clock.System,
) {
    private var started = false

    private val _shared = MutableStateFlow<Set<String>>(emptySet())

    /**
     * The sync IDs of the playlists the signed-in account shares with a link. Empty when signed out.
     */
    val shared: StateFlow<Set<String>> = _shared.asStateFlow()

    private val _members = MutableStateFlow<Map<String, List<String>>>(emptyMap())

    /**
     * The people each of the signed-in account's playlists is shared with, by sync ID, for the
     * playlists shared with anyone. Empty when signed out.
     */
    val members: StateFlow<Map<String, List<String>>> = _members.asStateFlow()

    /**
     * Playlists this device made invites to, with when the last one expires (epoch milliseconds),
     * so tabs added to them are shared through them before anyone has joined. Forgotten when the
     * app restarts; by then someone has usually joined.
     */
    private val invitedUntil = AtomicReference<Map<String, Long>>(emptyMap())

    private var shareTabsJob: Job? = null

    /**
     * Watch the signed-in account's shared playlists. Safe to call more than once.
     */
    fun start() {
        if (started) return
        started = true

        scope.launch {
            account.signedInUid.collectLatest { uid ->
                _shared.value = emptySet()
                _members.value = emptyMap()
                if (uid != null) {
                    var retryDelay = OBSERVE_RETRY_MIN_MS
                    while (true) {
                        try {
                            store.observeOwned(uid).collect { snapshot -> onOwnedPlaylists(uid, snapshot) }
                            break
                        } catch (ex: CancellationException) {
                            throw ex
                        } catch (ex: Exception) {
                            // the listener failed (and reported it): start it again
                            AppLog.w(TAG, "Couldn't watch the shared playlists, trying again in ${retryDelay / 1000}s", ex)
                            delay(retryDelay)
                            retryDelay = (retryDelay * 2).coerceAtMost(OBSERVE_RETRY_MAX_MS)
                        }
                    }
                }
            }
        }
    }

    private fun onOwnedPlaylists(uid: String, snapshot: RemotePlaylistStore.Snapshot) {
        val live = snapshot.documents.filterNot { RemotePlaylists.isDeleted(it.fields) }
        _shared.value = live.filter { it.fields[RemotePlaylists.VISIBILITY_FIELD] == RemotePlaylists.LINK }.map { it.id }.toSet()
        _members.value = live.associate { it.id to RemotePlaylists.membersOf(it.fields) }.filterValues { it.isNotEmpty() }
        if (snapshot.isFromCache) return

        // keep the private tabs in playlists shared with people joinable through them
        val now = clock.now().toEpochMilliseconds()
        val sharedWithPeople = live.filter { SharingRules.isSharedWithPeople(it.fields, invitedUntil.load()[it.id], now) }.map { it.id }
        if (sharedWithPeople.isEmpty()) return
        shareTabsJob?.cancel()
        shareTabsJob = scope.launch {
            for (syncId in sharedWithPeople) shareTabsThrough(syncId, uid)
        }
    }

    /**
     * Whether a playlist is shared with a link
     */
    fun isShared(syncId: String): Flow<Boolean> = shared.map { syncId in it }.distinctUntilChanged()

    /**
     * The people a playlist is shared with
     */
    fun membersOf(syncId: String): Flow<List<String>> = members.map { it[syncId].orEmpty() }.distinctUntilChanged()

    /**
     * Share a playlist, or return its link if it's already shared. Waits for the server to accept
     * the change, so the link works as soon as it's returned.
     *
     * @return The link to the shared playlist
     * @throws ShareException if it couldn't be shared
     */
    suspend fun share(playlistId: Int): String {
        val uid = account.signedInUid.value ?: throw ShareException(ShareProblem.SignInNeeded, "Sign in to share playlists")
        if (!account.isPlus.value) throw ShareException(ShareProblem.ProNeeded, "Sharing playlists needs Tabs Lite Pro")
        val playlist = dataAccess.getPlaylist(playlistId)
        if (playlist.syncId == PlaylistSync.FAVORITES_SYNC_ID || !RemotePlaylists.isId(playlist.syncId)) {
            throw ShareException(ShareProblem.NotShareable, "Playlist $playlistId can't be shared")
        }
        val link = SharedPlaylist.link(playlist.syncId)
        if (playlist.syncId in shared.value) return link
        // anyone with the link could see them
        if (dataAccess.hasPrivateTab(playlistId)) throw PrivateTabsException()
        // the rules don't allow both
        if (members.value[playlist.syncId].orEmpty().isNotEmpty()) throw SharedWithPeopleException()

        val logMessage = "Couldn't share playlist ${playlist.syncId}"
        // read from the server, so it fails at once offline, before anything is written
        val exists = shareWrite(SERVER_WRITE_TIMEOUT_MS, logMessage, ShareProblem.ShareFailed) { store.existsOnServer(playlist.syncId) }
        shareWrite(SERVER_WRITE_TIMEOUT_MS, logMessage, ShareProblem.ShareFailed, queuedOnTimeout = true, onQueued = { _shared.update { it + playlist.syncId } }) {
            if (exists) {
                store.update(playlist.syncId, RemotePlaylists.VISIBILITY_FIELD, RemotePlaylists.LINK)
            } else {
                // not synced to the account yet: upload it now, shared
                store.mergeAndWait(playlist.syncId, documentOf(uid, playlistId) + (RemotePlaylists.VISIBILITY_FIELD to RemotePlaylists.LINK))
            }
        }
        return link
    }

    /**
     * The synced document of a local playlist, for uploading it before it's shared
     */
    private suspend fun documentOf(uid: String, playlistId: Int): Map<String, Any> {
        val playlist = dataAccess.getPlaylist(playlistId)
        val entries = dataAccess.getOrderedEntriesInPlaylist(playlistId).map { it.toSyncEntry() }
        val content = PlaylistSync.contentOf(playlist.syncId, playlist.title, playlist.description, entries)
        return RemotePlaylists.document(uid, playlist.dateCreated, content, dataAccess.loadTabNames(entries.map { it.tabId }))
    }

    /**
     * Stop sharing a playlist, so its link stops working
     *
     * @throws ShareException if it couldn't be unshared
     */
    suspend fun stopSharing(syncId: String) {
        if (syncId !in shared.value) return
        shareWrite(SERVER_WRITE_TIMEOUT_MS, "Couldn't stop sharing playlist $syncId", ShareProblem.UnshareFailed, queuedOnTimeout = true, onQueued = { _shared.update { it - syncId } }) {
            store.update(syncId, RemotePlaylists.VISIBILITY_FIELD, RemotePlaylists.PRIVATE)
        }
    }

    //#region sharing with people

    /**
     * A new invite link to one of the account's playlists (Pro). Whoever opens it within
     * [SharingRules.INVITE_LIFETIME] and signs in can view the playlist, and the account's private
     * tabs in it.
     *
     * @throws SharingException if the playlist can't be shared with people
     * @throws TabsBackend.NoInternetException if the server can't be reached
     */
    suspend fun invite(playlistId: Int): String {
        val uid = account.signedInUid.value ?: throw SharingException(SharingProblem.SignInNeeded, "Sign in to share playlists")
        if (!account.isPlus.value) throw SharingException(SharingProblem.ProNeeded, "Inviting people needs Pro")
        val playlist = dataAccess.getPlaylist(playlistId)
        if (playlist.syncId == PlaylistSync.FAVORITES_SYNC_ID || !RemotePlaylists.isId(playlist.syncId)) {
            throw SharingException(SharingProblem.NotShareable, "Playlist $playlistId can't be shared")
        }
        if (playlist.syncId in shared.value) throw SharingException(SharingProblem.SharedWithLink, "Playlist ${playlist.syncId} is shared with a link")

        val secret = SharingRules.newSecret()
        val invite = SharingRules.newInvite(uid, clock.now().toEpochMilliseconds())
        try {
            withWriteTimeout {
                // not synced to the account yet: upload it now, private
                if (!store.existsOnServer(playlist.syncId)) store.mergeAndWait(playlist.syncId, documentOf(uid, playlistId))
                store.createInvite(playlist.syncId, secret, invite)
            }
        } catch (ex: AccessDeniedException) {
            throw SharingException(SharingProblem.NotShareable, "The server refused an invite to playlist ${playlist.syncId}", ex)
        }
        invitedUntil.update { it + (playlist.syncId to maxOf(it[playlist.syncId] ?: 0L, invite.expiresAtMs)) }
        shareTabsThrough(playlist.syncId, uid)
        return SharingRules.inviteLink(SharingRules.Target.Playlist, playlist.syncId, secret)
    }

    /**
     * Add a playlist to `shared_via` on the account's own private tabs in it, so its members can
     * join them. Failures are logged; it's tried again after the next sync.
     */
    private suspend fun shareTabsThrough(syncId: String, uid: String) {
        val playlist = dataAccess.getPlaylistBySyncId(syncId) ?: return
        val tabs = dataAccess.getTabsInPlaylist(playlist.playlistId)
        for (tabId in SharingRules.tabsToShareVia(tabs, syncId, uid)) {
            try {
                withWriteTimeout { backend.shareTabVia(tabId, syncId) }
                val stored = dataAccess.getTabInstance(tabId)
                dataAccess.upsert(stored.copy(sharedVia = (stored.sharedVia + syncId).distinct()))
            } catch (ex: CancellationException) {
                throw ex
            } catch (ex: AccessDeniedException) {
                // taken down, or submitted and approved meanwhile
                AppLog.w(TAG, "Couldn't share tab $tabId through playlist $syncId", ex)
            } catch (ex: Exception) {
                ErrorReports.unexpected(TAG, "Couldn't share tab $tabId through playlist $syncId", ex, "playlist.invite")
                return
            }
        }
    }

    /**
     * Who one of the account's playlists is shared with: its members, with the name each chose
     */
    suspend fun peopleWithAccess(playlistId: Int): List<SharingRules.Access> {
        val uid = account.signedInUid.value ?: return emptyList()
        val syncId = dataAccess.getPlaylist(playlistId).syncId
        val members = store.read(syncId)?.let(RemotePlaylists::membersOf).orEmpty()
        if (members.isEmpty()) return emptyList()
        return SharingRules.peopleWithAccess(members, store.readAccess(syncId), uid)
    }

    /**
     * Whether one of the account's playlists has invite links that still work
     */
    suspend fun hasLiveInvites(syncId: String): Boolean = store.hasLiveInvites(syncId, clock.now().toEpochMilliseconds())

    /**
     * Cancel the invite links to one of the account's playlists that still work, so nobody else
     * can join with them. People who joined stay.
     */
    suspend fun cancelInviteLinks(syncId: String) {
        try {
            withQueuedWriteTimeout { store.cancelLiveInvites(syncId, clock.now().toEpochMilliseconds()) }
        } finally {
            // cancelled, or will be once the deletions reach the server
            invitedUntil.update { it - syncId }
        }
    }

    /**
     * Take the person with [memberUid] off one of the account's playlists, and delete how they joined
     */
    suspend fun removeMember(syncId: String, memberUid: String) {
        try {
            withQueuedWriteTimeout { store.removeMember(syncId, memberUid) }
        } catch (ex: WriteQueuedException) {
            // they're removed once it reaches the server, so they're shown removed already
            _members.update { all -> (all + (syncId to all[syncId].orEmpty() - memberUid)).filterValues { it.isNotEmpty() } }
            throw ex
        }
        _members.update { all -> (all + (syncId to all[syncId].orEmpty() - memberUid)).filterValues { it.isNotEmpty() } }
    }

    /**
     * Join a playlist with the invite [secret] from its link, showing [name] to its owner. Does
     * nothing if the user is already a member, or owns it.
     *
     * @throws SharingException if the invite can't be used
     */
    suspend fun join(shareId: String, secret: String, name: String) {
        val uid = account.signedInUid.value ?: throw SharingException(SharingProblem.SignInNeeded, "Sign in to join a playlist")
        if (!RemotePlaylists.isId(shareId)) throw SharingException(SharingProblem.InviteNotWorking, "Not a playlist ID")
        val fields = store.read(shareId)
        if (fields != null && (fields[RemotePlaylists.OWNER_FIELD] == uid || SharingRules.isMember(fields, uid))) return

        val invite = store.readInvite(shareId, secret)
        when (val check = SharingRules.checkInvite(invite, clock.now().toEpochMilliseconds())) {
            SharingRules.InviteCheck.Missing -> throw SharingException(SharingProblem.InviteNotWorking, "No such invite to playlist $shareId")
            SharingRules.InviteCheck.Expired -> throw SharingException(SharingProblem.InviteExpired, "The invite to playlist $shareId expired")
            is SharingRules.InviteCheck.Live -> try {
                withQueuedWriteTimeout { store.join(shareId, uid, SharingRules.accessDocument(uid, name, SharingRules.Via.Invite(secret, check.by))) }
            } catch (ex: AccessDeniedException) {
                throw SharingException(SharingProblem.InviteNotWorking, "The server refused joining playlist $shareId", ex)
            }
        }
    }

    /**
     * Whether the signed-in user can open the playlist [shareId] already: they own it, they're one
     * of its members, or it's shared with a link
     */
    suspend fun hasAccess(shareId: String): Boolean {
        val uid = account.signedInUid.value ?: return false
        if (!RemotePlaylists.isId(shareId)) return false
        val fields = store.read(shareId) ?: return false
        return fields[RemotePlaylists.OWNER_FIELD] == uid || RemotePlaylists.parseShared(fields, uid) != null
    }

    /**
     * The name the signed-in user showed the owner when they joined the playlist [shareId], to show
     * the authors of its tabs too, or null if there's no record of it
     */
    suspend fun nameIn(shareId: String): String? {
        val uid = account.signedInUid.value ?: return null
        return try {
            store.readAccess(shareId, uid)?.name?.takeIf { it.isNotBlank() }
        } catch (ex: AccessDeniedException) {
            null
        }
    }

    //#endregion

    /**
     * Load a playlist someone shared, with a link or with the signed-in user
     *
     * @return The playlist, or null if there's no such shared playlist (or it was unshared)
     * @throws Exception if it couldn't be loaded
     */
    suspend fun load(shareId: String): SharedPlaylist.Snapshot? {
        if (!RemotePlaylists.isId(shareId)) return null
        // the rules only let others read a playlist while it's shared
        return store.read(shareId)?.let { fields -> RemotePlaylists.parseShared(fields, account.signedInUid.value) }
    }

    private companion object {
        const val OBSERVE_RETRY_MIN_MS = 5_000L
        const val OBSERVE_RETRY_MAX_MS = 5 * 60_000L
    }
}

/**
 * Run [write], giving up after [timeoutMs]. If it fails or times out, [logMessage] is logged and a
 * [ShareException] for [problem] (which the screen shows to the user) is thrown. The coroutine being
 * cancelled isn't a failure: that cancellation is passed on as it is.
 *
 * @param queuedOnTimeout Whether [write] is a write Firestore queues offline, so timing out means it
 * was sent and will take effect once the device is back online: then [onQueued] is called and a
 * [WriteQueuedException] is thrown instead
 */
internal suspend fun <T> shareWrite(
    timeoutMs: Long,
    logMessage: String,
    problem: ShareProblem,
    queuedOnTimeout: Boolean = false,
    onQueued: () -> Unit = {},
    write: suspend () -> T,
): T =
    try {
        withTimeout(timeoutMs) { write() }
    } catch (ex: Exception) {
        if (ex is CancellationException && ex !is TimeoutCancellationException) throw ex
        if (queuedOnTimeout && ex is TimeoutCancellationException) {
            AppLog.i("PlaylistSharing", "$logMessage yet: it's sent once the device is back online")
            onQueued()
            throw WriteQueuedException(logMessage, ex)
        }
        AppLog.w("PlaylistSharing", logMessage, ex)
        throw ShareException(problem, logMessage, ex)
    }

/**
 * The song and artist name of each of these tabs that's on the device, by tab ID
 */
internal suspend fun DataAccess.loadTabNames(tabIds: Collection<String>): Map<String, Pair<String, String>> =
    tabIds.distinct().chunked(500) // stay under SQLite's variable limit
        .flatMap { chunk -> getTabNames(chunk) }
        .associate { name -> name.tabId to (name.songName to name.artistName) }

/**
 * Why a playlist couldn't be shared or unshared, so the screen can say so in the user's language
 */
enum class ShareProblem {
    /** Nobody is signed in */
    SignInNeeded,

    /** Sharing playlists needs Tabs Lite Pro */
    ProNeeded,

    /** Favorites, or a playlist that isn't synced, can't be shared */
    NotShareable,

    /** Sharing failed or timed out, most likely because the device is offline */
    ShareFailed,

    /** Unsharing failed or timed out, most likely because the device is offline */
    UnshareFailed,

    /** The playlist has private tabs in it */
    PrivateTabs,

    /** The playlist is shared with people */
    SharedWithPeople,
}

/**
 * Thrown when a playlist couldn't be shared or unshared, because of [problem]. The message is only for logs: the
 * screen shows the text for [problem].
 */
open class ShareException(val problem: ShareProblem, message: String, cause: Throwable? = null) : Exception(message, cause)

/**
 * The playlist has private tabs in it, so it can't be shared with a link, where anyone with the link
 * could see them
 */
class PrivateTabsException : ShareException(ShareProblem.PrivateTabs, "The playlist has private tabs in it")

/**
 * The playlist is shared with people, so it can't also be shared with a link
 */
class SharedWithPeopleException : ShareException(ShareProblem.SharedWithPeople, "The playlist is shared with people")
