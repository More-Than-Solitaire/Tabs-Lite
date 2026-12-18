package com.gbros.tabslite.data.sync

import com.gbros.tabslite.data.AccountRepository
import com.gbros.tabslite.data.DataAccess
import com.gbros.tabslite.data.Preference
import com.gbros.tabslite.data.playlist.Playlist
import com.gbros.tabslite.data.sync.PlaylistSync.Action
import com.gbros.tabslite.utilities.ErrorReports
import com.gbros.tabslite.utilities.AppLog
import com.gbros.tabslite.utilities.TAG
import com.gbros.tabslite.utilities.AccessDeniedException
import com.gbros.tabslite.utilities.UsageMetrics
import kotlin.concurrent.atomics.AtomicReference
import kotlin.concurrent.atomics.update
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.FlowPreview
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.conflate
import kotlinx.coroutines.flow.debounce
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.filterNot
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

/**
 * Keeps Favorites and user playlists in sync with the signed-in Tabs Lite Pro account (its
 * documents in `playlists/{id}`, see [RemotePlaylists]). Runs only while someone is signed in with
 * Pro; local playlists are never touched otherwise, and stay on the device when Pro ends.
 *
 * Whenever the account's playlists (as the server has them) or the local ones change, every
 * playlist is reconciled with [PlaylistSync.plan] and the resulting actions are applied here. Edits
 * made offline stay in the local database until the server can be reached again, and are then
 * planned against the account's copy, so they're merged with edits made elsewhere meanwhile
 * rather than replacing them.
 *
 * Each write is a transaction that only writes if the account's copy is still the one the sync was
 * planned from ([RemotePlaylistStore.mergeIfUnchanged]), and is awaited, so a playlist is only
 * recorded as synced once the account has accepted it. If the account's copy changed in between
 * (a conflict), nothing is written and the next sync plans again from the new copy. The website
 * does the same (`web/src/account/sync.ts`). Owned by
 * [com.gbros.tabslite.data.PlaylistRepository].
 */
class PlaylistSyncer(
    private val dataAccess: DataAccess,
    private val account: AccountRepository,
    private val store: RemotePlaylistStore,
    private val scope: CoroutineScope,
) {
    private val mutex = Mutex()
    private var started = false

    /**
     * The content the account refused to save, as its hash by sync ID ([PlaylistSync.DELETION] for a
     * refused deletion), so it isn't written again until the playlist changes (see
     * [PlaylistSync.plan]). Cleared when the app restarts or another account starts syncing, so a
     * refused write is retried at most once per launch.
     */
    private val rejectedHashes = AtomicReference<Map<String, String>>(emptyMap())

    /**
     * This device's writes the account accepted that the listener hasn't shown yet, by sync ID. A
     * transaction's write only reaches the listener's copy once the server sends it back, and until
     * then the last snapshot (which is planned from again whenever the local playlists change)
     * still has the playlist as it was before, which would look like an edit made elsewhere and be
     * applied here, undoing the upload until the listener caught up. So while a snapshot still has
     * the playlist as it was before the write, it's planned from as written instead. Forgotten once
     * a snapshot has anything else (this write, or a later one from elsewhere), or a write to it
     * conflicts (the account has moved on), and when another account starts syncing.
     */
    private val unconfirmedWrites = AtomicReference<Map<String, UnconfirmedWrite>>(emptyMap())

    /**
     * A write to a playlist the listener hasn't shown yet
     *
     * @property before [contentKey] of the document the write was planned from
     * @property document The document as the write left it
     */
    private class UnconfirmedWrite(val before: String?, val document: Map<String, Any?>)

    /**
     * Start syncing whenever a Pro account is signed in. Safe to call more than once.
     */
    fun start() {
        if (started) return
        started = true

        scope.launch {
            combine(account.signedInUid, account.isPlus) { uid, plus -> if (plus) uid else null }
                .distinctUntilChanged()
                .collectLatest { uid ->
                    // collectLatest cancels the previous account's sync when this changes
                    if (uid != null) syncAccountWithRetries(uid)
                }
        }
    }

    /**
     * [syncAccount], started again after a delay whenever it fails, e.g. when Firestore's listener
     * reports an error (which ends its flow), so syncing doesn't stop until the next sign-in
     */
    private suspend fun syncAccountWithRetries(uid: String) {
        var retryDelay = FAVORITES_RETRY_MIN_MS
        while (true) {
            try {
                syncAccount(uid)
                return
            } catch (ex: CancellationException) {
                throw ex
            } catch (ex: Exception) {
                // the source of the failure already reported it
                AppLog.w(TAG, "Playlist sync stopped, trying again in ${retryDelay / 1000}s", ex)
                delay(retryDelay)
                retryDelay = (retryDelay * 2).coerceAtMost(FAVORITES_RETRY_MAX_MS)
            }
        }
    }

    @OptIn(FlowPreview::class)
    private suspend fun syncAccount(uid: String) = coroutineScope {
        rejectedHashes.store(emptyMap())
        unconfirmedWrites.store(emptyMap())
        prepareLocal(uid)
        val ids = RemotePlaylists.Ids(favoritesId = resolveFavoritesId(uid))

        // Only plan from what the server has: a cached snapshot can be stale or incomplete, and
        // reconciling against it could resurrect or drop playlists, or overwrite edits made on
        // other devices while this one was offline. Local changes made meanwhile are picked up by
        // the next server snapshot, which reads the local playlists afresh.
        val remote = store.observeOwned(uid)
        val localChanges = dataAccess.observePlaylistChanges().debounce(LOCAL_CHANGE_DEBOUNCE_MS)
        // bumped to sync again after a conflict or a write that didn't reach the server
        val retries = MutableStateFlow(0)
        var retriesInARow = 0
        combine(remote, localChanges, retries) { snapshot, _, _ -> snapshot }
            .filterNot { snapshot -> snapshot.isFromCache }
            .conflate()
            .collect { snapshot ->
                val outcomes = try {
                    reconcile(Account(uid, ids), snapshot)
                } catch (ex: CancellationException) {
                    throw ex
                } catch (ex: Exception) {
                    ErrorReports.unexpected(TAG, "Playlist sync failed", ex, "playlist.sync")
                    UsageMetrics.playlistSyncFinished(if (ErrorReports.isExpected(ex)) UsageMetrics.Outcome.OFFLINE else UsageMetrics.Outcome.ERROR)
                    return@collect
                }
                UsageMetrics.playlistSyncFinished(
                    when {
                        Outcome.FAILED in outcomes -> UsageMetrics.Outcome.ERROR
                        Outcome.OFFLINE in outcomes -> UsageMetrics.Outcome.OFFLINE
                        Outcome.REFUSED in outcomes -> UsageMetrics.Outcome.UNAVAILABLE
                        else -> UsageMetrics.Outcome.SUCCESS
                    }
                )
                // After a conflict the account's new copy usually arrives in a snapshot by itself,
                // and after going offline the server's next snapshot comes on reconnecting, either
                // of which syncs again. But the listener may not have noticed a short loss of
                // connection, or be slow, so sync again after a while anyway, a few times.
                if ((Outcome.CONFLICT in outcomes || Outcome.OFFLINE in outcomes) && retriesInARow < MAX_RETRIES) {
                    val wait = (RETRY_MIN_MS shl retriesInARow).coerceAtMost(FAVORITES_RETRY_MAX_MS)
                    retriesInARow++
                    launch {
                        delay(wait)
                        retries.value++
                    }
                } else {
                    retriesInARow = 0
                }
            }
    }

    /**
     * How carrying out one action went
     */
    private enum class Outcome {
        DONE,

        /** The account's copy changed since the sync was planned, so nothing was written; the next sync plans again */
        CONFLICT,

        /** The server couldn't be reached, or didn't answer in time */
        OFFLINE,

        /** The account refused the write (Pro may have just ended) */
        REFUSED,

        /** Something unexpected went wrong, and was reported */
        FAILED,
    }

    /**
     * Where the signed-in account's playlists are written
     */
    private class Account(val uid: String, val ids: RemotePlaylists.Ids)

    /**
     * Get local playlists ready to sync with [uid]'s account. Playlists from older versions get
     * valid IDs, since the account can't save their old ones.
     *
     * If a different account synced last (or none did), the playlists here are merged into this
     * one, as [PlaylistSync.switchAccount] describes: they get this account's sync IDs (their old
     * IDs are the previous account's documents, which this account can't write), the ones they had
     * when it last synced here or new ones, and what was synced with the previous account is put
     * aside until it's signed in again. So switching to another account and back matches the
     * playlists up with the first account's copies again, rather than duplicating them.
     */
    private suspend fun prepareLocal(uid: String) = mutex.withLock {
        dataAccess.upgradeSyncIds()
        val previousUid = dataAccess.getPreferenceValue(Preference.SYNC_ACCOUNT_UID)
        if (previousUid != uid) dataAccess.switchSyncAccount(previousUid, uid)
    }

    /**
     * The document ID of the account's Favorites (`users/{uid}.favoritesPlaylistId`), choosing one
     * if the account doesn't have one yet. A transaction, so two devices syncing for the first time
     * agree on one. Needs the server, so it retries until it's reached.
     */
    private suspend fun resolveFavoritesId(uid: String): String {
        var retryDelay = FAVORITES_RETRY_MIN_MS
        while (true) {
            try {
                return store.getOrCreateFavoritesId(uid, RemotePlaylists::newId)
            } catch (ex: CancellationException) {
                throw ex
            } catch (ex: Exception) {
                AppLog.w(TAG, "Couldn't load the account's Favorites ID", ex)
                delay(retryDelay)
                retryDelay = (retryDelay * 2).coerceAtMost(FAVORITES_RETRY_MAX_MS)
            }
        }
    }

    /**
     * Bring every playlist in sync with the account's copy in [snapshot], which came from the
     * server. Writes to different playlists go out together, so one slow or failed write doesn't
     * hold up the others.
     */
    private suspend fun reconcile(account: Account, snapshot: RemotePlaylistStore.Snapshot): List<Outcome> = mutex.withLock {
        val local = loadLocal()
        val listed = snapshot.documents.associate { document -> account.ids.toLocal(document.id) to document.fields }
        val documents = withUnconfirmedWrites(listed + readUnlisted(account, local.map { it.syncId }.filter { it !in listed }))
        val remote = documents.map { (syncId, fields) -> RemotePlaylists.parseRemote(syncId, fields) }
        val localHashes = local.associate { playlist -> playlist.syncId to playlist.content.hash }
        val syncStates = dataAccess.getSyncStates().associateBy { state -> state.syncId }
        val lastSyncedHashes = syncStates.mapValues { (_, state) -> state.lastSyncedHash }
        val lastSyncedContents = syncStates.mapNotNull { (id, state) -> PlaylistSync.decode(state.lastSyncedContent)?.let { id to it } }.toMap()

        val actions = PlaylistSync.plan(local, remote, lastSyncedHashes, rejectedHashes.load(), lastSyncedContents)
        coroutineScope {
            actions.map { action -> async { perform(account, action, localHashes[action.syncId], documents[action.syncId]) } }.awaitAll()
        }
    }

    /**
     * The account's copies of the playlists [syncIds] that this device has but the snapshot doesn't
     * list, read from the server one by one. The snapshot only has live playlists, so each is a
     * tombstone (deleted on another device), or has no document: not uploaded yet, which the plan
     * then uploads. Usually there are none, or only a few: new playlists, and ones just deleted
     * elsewhere, which are then deleted here.
     */
    private suspend fun readUnlisted(account: Account, syncIds: List<String>): Map<String, Map<String, Any?>> = coroutineScope {
        syncIds.map { syncId -> async { store.read(account.ids.toRemote(syncId))?.let { fields -> syncId to fields } } }
            .awaitAll()
            .filterNotNull()
            .toMap()
    }

    /**
     * The account's playlist [documents] from a snapshot, with this device's [unconfirmedWrites] in
     * place of the copies from before them that the snapshot still has
     */
    private fun withUnconfirmedWrites(documents: Map<String, Map<String, Any?>>): Map<String, Map<String, Any?>> {
        val unconfirmed = unconfirmedWrites.load()
        if (unconfirmed.isEmpty()) return documents
        val result = documents.toMutableMap()
        for ((syncId, write) in unconfirmed) {
            if (contentKey(syncId, documents[syncId]) == write.before) {
                // the snapshot is from before this device's write
                result[syncId] = write.document
            } else {
                // the snapshot has the write, or something written after it
                unconfirmedWrites.update { it - syncId }
            }
        }
        return result
    }

    private suspend fun loadLocal(): List<PlaylistSync.LocalPlaylist> {
        val userPlaylists = dataAccess.getSyncedUserPlaylists()
            .map { playlist ->
                PlaylistSync.LocalPlaylist(
                    syncId = playlist.syncId,
                    dateCreated = playlist.dateCreated,
                    content = PlaylistSync.contentOf(playlist.syncId, playlist.title, playlist.description, loadEntries(playlist.playlistId)),
                )
            }

        // Favorites always exists, even before its playlist row is created on first launch, so it's
        // never mistaken for deleted
        val favorites = PlaylistSync.LocalPlaylist(
            syncId = PlaylistSync.FAVORITES_SYNC_ID,
            dateCreated = 0L,
            content = PlaylistSync.contentOf(PlaylistSync.FAVORITES_SYNC_ID, "", "", loadEntries(Playlist.FAVORITES_PLAYLIST_ID)),
        )
        return userPlaylists + favorites
    }

    private suspend fun loadEntries(playlistId: Int): List<PlaylistSync.Entry> =
        dataAccess.getOrderedEntriesInPlaylist(playlistId).map { it.toSyncEntry() }

    /**
     * Carry out [action]. Local changes are only made if the local playlist still has [localHash],
     * the hash it had when the action was planned: if the user changed it since, the action is
     * skipped, and their change starts the next sync, which plans again from it. Failures are
     * logged (and reported if unexpected) rather than thrown, so the other playlists still sync.
     *
     * @param planned The playlist's document in the account when the action was planned (null if
     * it had none), which a write checks the account still has
     */
    private suspend fun perform(account: Account, action: Action, localHash: String?, planned: Map<String, Any?>?): Outcome = try {
        when (action) {
            is Action.Upload -> {
                if (!write(account, action, planned, documentOf(account, action.playlist.dateCreated, action.playlist.content))) return Outcome.CONFLICT
                // even if the playlist was edited meanwhile, this is what the account has now
                dataAccess.upsert(SyncState.of(action.syncId, action.playlist.content))
            }
            is Action.ApplyRemote -> {
                if (!dataAccess.applySyncedPlaylist(action.syncId, action.playlist.dateCreated, action.playlist.content, localHash)) skipped(action)
                else dataAccess.upsert(SyncState.of(action.syncId, action.playlist.content))
            }
            is Action.Merge -> {
                if (!write(account, action, planned, documentOf(account, action.dateCreated, action.merged))) return Outcome.CONFLICT
                // Edited meanwhile: the account has the merged copy, but this device doesn't, so the
                // sync state stays where both last matched, and the next sync merges the edit in.
                if (!dataAccess.applySyncedPlaylist(action.syncId, action.dateCreated, action.merged, localHash)) skipped(action)
                else dataAccess.upsert(SyncState.of(action.syncId, action.merged))
            }
            is Action.DeleteLocal -> {
                if (!dataAccess.deleteSyncedPlaylist(action.syncId, localHash)) skipped(action)
                else dataAccess.deleteSyncState(action.syncId)
            }
            is Action.UploadDeletion -> {
                // Favorites can't be deleted
                if (action.syncId != PlaylistSync.FAVORITES_SYNC_ID) {
                    // The sync state stays until a snapshot shows the account has the tombstone
                    // (that sync then forgets it). If the account refuses it, the sync state is what
                    // tells the next sync it was deleted here rather than never downloaded, so it
                    // isn't downloaded again.
                    if (!write(account, action, planned, RemotePlaylists.tombstone(account.uid))) return Outcome.CONFLICT
                }
            }
            is Action.MarkSynced -> dataAccess.upsert(SyncState.of(action.syncId, action.content))
            is Action.Forget -> dataAccess.deleteSyncState(action.syncId)
        }
        Outcome.DONE
    } catch (ex: CancellationException) {
        throw ex
    } catch (ex: AccessDeniedException) {
        AppLog.w(TAG, "The account refused playlist ${action.syncId}", ex)
        Outcome.REFUSED
    } catch (ex: Exception) {
        if (ErrorReports.isExpected(ex)) {
            AppLog.w(TAG, "Couldn't sync playlist ${action.syncId}, as the server couldn't be reached", ex)
            Outcome.OFFLINE
        } else {
            ErrorReports.unexpected(TAG, "Couldn't sync playlist ${action.syncId}", ex, "playlist.sync")
            Outcome.FAILED
        }
    }

    private fun skipped(action: Action) {
        AppLog.i(TAG, "Playlist ${action.syncId} changed while syncing; it's synced again from its changes")
    }

    private suspend fun documentOf(account: Account, dateCreated: Long, content: PlaylistSync.Content): Map<String, Any> =
        RemotePlaylists.document(account.uid, dateCreated, content, dataAccess.loadTabNames(content.entries.map { it.tabId }))

    /**
     * Merge [fields] into the account's document for [action] (so fields sync doesn't write, like
     * its visibility, are kept), if its content is still what it was in [planned], the document
     * the action was planned from. Waits for the server, for at most [SERVER_WRITE_TIMEOUT_MS].
     *
     * If the account refuses it, [rejectedHashes] keeps it from being written again until the
     * playlist changes. The sync state isn't touched, so the next sync still sees this device's
     * edit as unsent, and has the base to merge it against.
     *
     * @return Whether it was written: false if the account's copy changed since (a conflict)
     * @throws AccessDeniedException if the account refused it
     */
    private suspend fun write(account: Account, action: Action, planned: Map<String, Any?>?, fields: Map<String, Any>): Boolean {
        val syncId = action.syncId
        val expected = contentKey(syncId, planned)
        val written = try {
            withWriteTimeout {
                store.mergeIfUnchanged(account.ids.toRemote(syncId), fields) { current -> contentKey(syncId, current) == expected }
            }
        } catch (ex: AccessDeniedException) {
            PlaylistSync.writtenHash(action)?.let { hash -> rejectedHashes.update { it + (syncId to hash) } }
            throw ex
        }
        if (written) {
            rejectedHashes.update { it - syncId }
            val document = planned.orEmpty() + fields
            if (contentKey(syncId, document) != expected) {
                unconfirmedWrites.update { it + (syncId to UnconfirmedWrite(expected, document)) }
            }
        } else {
            // the account has moved on from what this device last wrote, if anything
            unconfirmedWrites.update { it - syncId }
            AppLog.i(TAG, "Playlist $syncId changed in the account while syncing; it's synced again from its changes")
        }
        return written
    }

    /**
     * What a write checks hasn't changed in a playlist's document: whether it's deleted, and its
     * content. Null for no document.
     */
    private fun contentKey(syncId: String, fields: Map<String, Any?>?): String? =
        fields?.let { RemotePlaylists.parseRemote(syncId, it) }?.let { playlist -> "${playlist.deleted} ${playlist.content.hash}" }

    companion object {
        private const val LOCAL_CHANGE_DEBOUNCE_MS = 1000L
        private const val FAVORITES_RETRY_MIN_MS = 5_000L
        private const val FAVORITES_RETRY_MAX_MS = 5 * 60_000L
        private const val RETRY_MIN_MS = 5_000L
        private const val MAX_RETRIES = 5
    }
}
