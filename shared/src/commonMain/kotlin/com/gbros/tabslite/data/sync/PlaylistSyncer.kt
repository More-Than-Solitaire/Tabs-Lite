package com.gbros.tabslite.data.sync

import com.gbros.tabslite.data.AccountRepository
import com.gbros.tabslite.data.DataAccess
import com.gbros.tabslite.data.Preference
import com.gbros.tabslite.data.playlist.Playlist
import com.gbros.tabslite.data.sync.PlaylistSync.Action
import com.gbros.tabslite.utilities.ErrorReports
import com.gbros.tabslite.utilities.AppLog
import com.gbros.tabslite.utilities.TAG
import com.gbros.tabslite.utilities.UsageMetrics
import kotlin.concurrent.atomics.AtomicReference
import kotlin.concurrent.atomics.update
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.FlowPreview
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.conflate
import kotlinx.coroutines.flow.debounce
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.dropWhile
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

/**
 * Keeps Favorites and user playlists in sync with the signed-in Tabs Lite Pro account (its
 * documents in `playlists/{id}`, see [RemotePlaylists]). Runs only while someone is signed in with
 * Pro; local playlists are never touched otherwise, and stay on the device when Pro ends.
 *
 * Whenever the account's playlists or the local ones change, every playlist is reconciled with
 * [PlaylistSync.plan] and the resulting actions are applied here. The [store] queues writes while
 * offline, so edits made offline are uploaded once the device reconnects. Owned by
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
     * refused deletion), so it isn't written again
     * until the playlist changes (see [PlaylistSync.plan]). Cleared when the app restarts or another
     * account starts syncing, so a refused write is retried at most once per launch.
     */
    private val rejectedHashes = AtomicReference<Map<String, String>>(emptyMap())

    /**
     * How many writes of each playlist (by document ID) sent since the app started the server hasn't
     * answered yet. Their callbacks settle the playlist's sync state; a write from before the app
     * was closed has none, so [settleUnconfirmed] does it.
     */
    private val unansweredWrites = AtomicReference<Map<String, Int>>(emptyMap())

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
    private suspend fun syncAccount(uid: String) {
        rejectedHashes.store(emptyMap())
        pendingRestores.store(emptyMap())
        prepareLocal(uid)
        val ids = RemotePlaylists.Ids(favoritesId = resolveFavoritesId(uid))

        // Wait for the first snapshot from the server before doing anything: a cached snapshot can
        // be stale or incomplete, and reconciling against it could resurrect or drop playlists.
        val remote = store.observeOwned(uid).dropWhile { snapshot -> snapshot.isFromCache }
        val localChanges = dataAccess.observePlaylistChanges().debounce(LOCAL_CHANGE_DEBOUNCE_MS)
        combine(remote, localChanges) { snapshot, _ -> snapshot }
            .conflate()
            .collect { snapshot ->
                try {
                    reconcile(Account(uid, ids), snapshot)
                    UsageMetrics.playlistSyncFinished(UsageMetrics.Outcome.SUCCESS)
                } catch (ex: CancellationException) {
                    throw ex
                } catch (ex: Exception) {
                    ErrorReports.unexpected(TAG, "Playlist sync failed", ex, "playlist.sync")
                    UsageMetrics.playlistSyncFinished(if (ErrorReports.isExpected(ex)) UsageMetrics.Outcome.OFFLINE else UsageMetrics.Outcome.ERROR)
                }
            }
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

    private suspend fun reconcile(account: Account, snapshot: RemotePlaylistStore.Snapshot) = mutex.withLock {
        applyPendingRestores()
        val remote = snapshot.documents.map { document ->
            RemotePlaylists.parseRemote(account.ids.toLocal(document.id), document.fields)
        }
        settleUnconfirmed(account, snapshot, remote)
        val local = loadLocal()
        val localHashes = local.associate { playlist -> playlist.syncId to playlist.content.hash }
        val syncStates = dataAccess.getSyncStates().associateBy { state -> state.syncId }
        val lastSyncedHashes = syncStates.mapValues { (_, state) -> state.lastSyncedHash }
        val lastSyncedContents = syncStates.mapNotNull { (id, state) -> PlaylistSync.decode(state.lastSyncedContent)?.let { id to it } }.toMap()

        for (action in PlaylistSync.plan(local, remote, lastSyncedHashes, rejectedHashes.load(), lastSyncedContents)) {
            try {
                perform(account, action, localHashes[action.syncId], syncStates[action.syncId])
            } catch (ex: CancellationException) {
                throw ex
            } catch (ex: Exception) {
                AppLog.w(TAG, "Couldn't sync playlist ${action.syncId}", ex)
            }
        }
    }

    /**
     * Settle the sync states of playlists sent to the account before the app was closed, now that the
     * account shows whether it accepted them ([SyncState.isUnconfirmed]). If it didn't, the sync state
     * goes back to what the account last had, so the edit here is sent again or merged, rather than
     * replaced by the account's older copy.
     */
    private suspend fun settleUnconfirmed(account: Account, snapshot: RemotePlaylistStore.Snapshot, remote: List<PlaylistSync.RemotePlaylist>) {
        if (snapshot.isFromCache) return
        val unconfirmed = dataAccess.getSyncStates().filter { it.isUnconfirmed }
        if (unconfirmed.isEmpty()) return
        val fieldsById = snapshot.documents.associate { document -> document.id to document.fields }
        val remoteById = remote.associateBy { it.syncId }
        for (state in unconfirmed) {
            val documentId = account.ids.toRemote(state.syncId)
            if (documentId in unansweredWrites.load()) continue // its callback settles it
            // a write still waiting to be sent shows in the snapshot, without the server's time
            if (fieldsById[documentId]?.get(RemotePlaylists.UPDATED_AT_FIELD) == null) continue
            if (remoteById[state.syncId]?.content?.hash == state.lastSyncedHash) {
                dataAccess.upsert(state.confirmed())
            } else {
                val accepted = state.beforeUnconfirmed()
                if (accepted != null) dataAccess.upsert(accepted) else dataAccess.deleteSyncState(state.syncId)
            }
        }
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
     * skipped, and their change starts the next sync, which plans again from it.
     *
     * @param syncState The playlist's sync state when the action was planned, which a refused
     * write goes back to
     */
    private suspend fun perform(account: Account, action: Action, localHash: String?, syncState: SyncState?) {
        when (action) {
            is Action.Upload -> {
                write(account, action.syncId, action.playlist.dateCreated, action.playlist.content, syncState)
                dataAccess.upsert(SyncState.sent(action.syncId, action.playlist.content, syncState))
            }
            is Action.ApplyRemote -> {
                if (!dataAccess.applySyncedPlaylist(action.syncId, action.playlist.dateCreated, action.playlist.content, localHash)) return skipped(action)
                dataAccess.upsert(SyncState.of(action.syncId, action.playlist.content))
            }
            is Action.Merge -> {
                if (!dataAccess.applySyncedPlaylist(action.syncId, action.dateCreated, action.merged, localHash)) return skipped(action)
                write(account, action.syncId, action.dateCreated, action.merged, syncState)
                dataAccess.upsert(SyncState.sent(action.syncId, action.merged, syncState))
            }
            is Action.DeleteLocal -> {
                if (!dataAccess.deleteSyncedPlaylist(action.syncId, localHash)) return skipped(action)
                dataAccess.deleteSyncState(action.syncId)
            }
            is Action.UploadDeletion -> {
                if (action.syncId == PlaylistSync.FAVORITES_SYNC_ID) return // Favorites can't be deleted
                // The sync state stays until the account has the tombstone (the next sync then
                // forgets it). If the account refuses it, the rollback brings the playlist back in
                // the account, and the sync state is what tells the next sync it was deleted here
                // rather than never downloaded, so it isn't downloaded again.
                // The store shows the tombstone before the server accepts it, so a sync in between
                // may already have forgotten the sync state; a refusal puts it back.
                rejectedHashes.update { it - action.syncId }
                send(account.ids.toRemote(action.syncId), RemotePlaylists.tombstone(account.uid)) { ex ->
                    rejectedHashes.update { it + (action.syncId to PlaylistSync.DELETION) }
                    AppLog.w(TAG, "Couldn't delete synced playlist ${action.syncId}", ex)
                    restoreSyncState(action.syncId, previous = syncState, ifNowOneOf = setOf(null, syncState?.lastSyncedHash))
                }
            }
            is Action.MarkSynced -> dataAccess.upsert(SyncState.of(action.syncId, action.content))
            is Action.Forget -> dataAccess.deleteSyncState(action.syncId)
        }
    }

    private fun skipped(action: Action) {
        AppLog.i(TAG, "Playlist ${action.syncId} changed while syncing; it's synced again from its changes")
    }

    /**
     * Write a playlist to the account. It's merged into the document so its visibility is kept. The
     * write isn't awaited: the [store] applies it locally right away and sends it when online,
     * which can be much later.
     *
     * @param previousState The playlist's sync state before this write, which it goes back to if
     * the account refuses the write
     */
    private suspend fun write(account: Account, syncId: String, dateCreated: Long, content: PlaylistSync.Content, previousState: SyncState?) {
        val names = dataAccess.loadTabNames(content.entries.map { it.tabId })
        val document = RemotePlaylists.document(account.uid, dateCreated, content, names)
        rejectedHashes.update { it - syncId }
        send(account.ids.toRemote(syncId), document, onAccepted = { confirm(account, syncId, content) }) { ex ->
            // Rejected (for example Pro just ended). The store rolls the write back, which starts
            // another sync, so remember not to write this content again until the playlist changes.
            // The sync state goes back to what the account last had (unless a later sync moved it
            // on), so the next sync sees this device's edit as unsent rather than the account's
            // older copy as newer, and still has the base to merge against.
            rejectedHashes.update { it + (syncId to content.hash) }
            AppLog.w(TAG, "Couldn't upload playlist $syncId", ex)
            restoreSyncState(syncId, previous = previousState, ifNowOneOf = setOf(content.hash))
        }
    }

    /**
     * Merge [fields] into the document [documentId], counting it in [unansweredWrites] until the server answers
     */
    private fun send(documentId: String, fields: Map<String, Any>, onAccepted: () -> Unit = {}, onRejected: (Exception) -> Unit) {
        unansweredWrites.update { it + (documentId to (it[documentId] ?: 0) + 1) }
        fun answered() = unansweredWrites.update { counts ->
            val left = (counts[documentId] ?: 1) - 1
            if (left > 0) counts + (documentId to left) else counts - documentId
        }
        store.merge(
            documentId,
            fields,
            onAccepted = { answered(); onAccepted() },
            onRejected = { ex -> answered(); onRejected(ex) },
        )
    }

    /**
     * Record that the account accepted [content], unless another account syncs here now
     */
    private fun confirm(account: Account, syncId: String, content: PlaylistSync.Content) {
        scope.launch {
            mutex.withLock {
                if (dataAccess.getPreferenceValue(Preference.SYNC_ACCOUNT_UID) != account.uid) return@withLock
                val state = dataAccess.getSyncState(syncId)?.takeIf { it.isUnconfirmed } ?: return@withLock
                val accepted = SyncState.of(syncId, content)
                dataAccess.upsert(
                    // edited again since: what the account has now is what that edit goes back to if it's refused
                    if (state.lastSyncedHash == accepted.lastSyncedHash) state.confirmed()
                    else state.copy(confirmedHash = accepted.lastSyncedHash, confirmedContent = accepted.lastSyncedContent)
                )
            }
        }
    }

    /**
     * A sync state to put back because the account refused a write: [previous], if the sync state
     * is still one of [ifNowOneOf] (a hash, or null for none), so a later sync's isn't overwritten
     */
    private class Restore(val previous: SyncState?, val ifNowOneOf: Set<String?>)

    /**
     * Restores waiting for the next sync, by sync ID, in the order the refusals came. A refused
     * write's rollback starts a sync, which applies these before planning, so it never plans from
     * the sync state the refused write left.
     *
     * A playlist can have several: edited twice offline, it has two writes, each one's sync state
     * the one before it (H0 → H1 → H2). When the account refuses both, both restores are needed,
     * latest first (H2 back to H1, then H1 back to H0); keeping only one would leave the sync state
     * at H1, which the account never had, and the next merge would drop what H1 added. A restore
     * whose sync state doesn't match yet (its refusal came first) waits for the others.
     */
    private val pendingRestores = AtomicReference<Map<String, List<Restore>>>(emptyMap())

    private fun restoreSyncState(syncId: String, previous: SyncState?, ifNowOneOf: Set<String?>) {
        val restore = Restore(previous, ifNowOneOf)
        pendingRestores.update { it + (syncId to it[syncId].orEmpty() + restore) }
        scope.launch { mutex.withLock { applyPendingRestores() } }
    }

    /**
     * Apply [pendingRestores], each playlist's latest first, for as long as one matches its sync
     * state. Ones that don't match stay pending. Only call while holding [mutex].
     */
    private suspend fun applyPendingRestores() {
        val applied = mutableSetOf<Restore>()
        for ((syncId, restores) in pendingRestores.load()) {
            val waiting = restores.toMutableList()
            while (true) {
                val now = dataAccess.getSyncState(syncId)?.lastSyncedHash
                val restore = waiting.lastOrNull { now in it.ifNowOneOf } ?: break
                if (restore.previous != null) dataAccess.upsert(restore.previous) else dataAccess.deleteSyncState(syncId)
                waiting -= restore
                applied += restore
            }
        }
        if (applied.isEmpty()) return
        pendingRestores.update { pending ->
            pending.mapValues { (_, restores) -> restores.filter { it !in applied } }.filterValues { it.isNotEmpty() }
        }
    }

    companion object {
        private const val LOCAL_CHANGE_DEBOUNCE_MS = 1000L
        private const val FAVORITES_RETRY_MIN_MS = 5_000L
        private const val FAVORITES_RETRY_MAX_MS = 5 * 60_000L
    }
}
