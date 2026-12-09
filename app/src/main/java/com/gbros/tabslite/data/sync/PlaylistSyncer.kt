package com.gbros.tabslite.data.sync

import android.util.Log
import com.gbros.tabslite.data.AccountRepository
import com.gbros.tabslite.data.DataAccess
import com.gbros.tabslite.data.Preference
import com.gbros.tabslite.data.playlist.Playlist
import com.gbros.tabslite.data.sync.PlaylistSync.Action
import com.gbros.tabslite.utilities.ErrorReports
import com.gbros.tabslite.utilities.TAG
import com.gbros.tabslite.utilities.UsageMetrics
import com.google.firebase.Firebase
import com.google.firebase.firestore.CollectionReference
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.MetadataChanges
import com.google.firebase.firestore.Query
import com.google.firebase.firestore.QuerySnapshot
import com.google.firebase.firestore.SetOptions
import com.google.firebase.firestore.firestore
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.FlowPreview
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.conflate
import kotlinx.coroutines.flow.debounce
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.dropWhile
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.tasks.await
import java.util.concurrent.ConcurrentHashMap

/**
 * Keeps Favorites and user playlists in sync with the signed-in Tabs Lite Pro account (its
 * documents in `playlists/{id}`, see [RemotePlaylists]). Runs only while someone is signed in with
 * Pro; local playlists are never touched otherwise, and stay on the device when Pro ends.
 *
 * Whenever the account's playlists or the local ones change, every playlist is reconciled with
 * [PlaylistSync.plan] and the resulting actions are applied here. Firestore queues writes while
 * offline, so edits made offline are uploaded once the device reconnects. Owned by
 * [com.gbros.tabslite.data.PlaylistRepository].
 */
class PlaylistSyncer(
    private val dataAccess: DataAccess,
    private val account: AccountRepository,
    private val scope: CoroutineScope,
) {
    private val mutex = Mutex()
    private var started = false

    /**
     * The content the account refused to save, as its hash by sync ID, so it isn't written again
     * until the playlist changes (see [PlaylistSync.plan]). Cleared when the app restarts or another
     * account starts syncing, so a refused write is retried at most once per launch.
     */
    private val rejectedHashes = ConcurrentHashMap<String, String>()

    /**
     * Start syncing whenever a Pro account is signed in. Safe to call more than once.
     */
    fun start() {
        if (started) return
        started = true

        scope.launch {
            combine(account.currentUser, account.isPlus) { user, plus -> if (plus) user?.uid else null }
                .distinctUntilChanged()
                .collectLatest { uid ->
                    // collectLatest cancels the previous account's sync when this changes
                    if (uid != null) syncAccount(uid)
                }
        }
    }

    @OptIn(FlowPreview::class)
    private suspend fun syncAccount(uid: String) {
        rejectedHashes.clear()
        prepareLocal(uid)
        val ids = RemotePlaylists.Ids(favoritesId = resolveFavoritesId(uid))
        val collection = Firebase.firestore.collection(RemotePlaylists.COLLECTION)
        val query = collection.whereEqualTo(RemotePlaylists.OWNER_FIELD, uid)

        // Wait for the first snapshot from the server before doing anything: a cached snapshot can
        // be stale or incomplete, and reconciling against it could resurrect or drop playlists.
        val remote = remoteSnapshots(query).dropWhile { snapshot -> snapshot.metadata.isFromCache }
        val localChanges = dataAccess.observePlaylistChanges().debounce(LOCAL_CHANGE_DEBOUNCE_MS)
        combine(remote, localChanges) { snapshot, _ -> snapshot }
            .conflate()
            .collect { snapshot ->
                try {
                    reconcile(Account(uid, ids, collection), snapshot)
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
    private class Account(val uid: String, val ids: RemotePlaylists.Ids, val collection: CollectionReference)

    /**
     * Get local playlists ready to sync with [uid]'s account. Playlists from older versions get
     * valid IDs, since the account can't save their old ones. If a different account synced last,
     * what was synced with it is forgotten, so this device merges with the new account instead of
     * deleting playlists that are missing from it, and the playlists get new sync IDs: their old IDs
     * are the previous account's documents, which this account can't write.
     */
    private suspend fun prepareLocal(uid: String) = mutex.withLock {
        dataAccess.upgradeSyncIds()
        if (dataAccess.getPreferenceValue(Preference.SYNC_ACCOUNT_UID) != uid) {
            dataAccess.clearSyncStates()
            dataAccess.regenerateSyncIds()
            dataAccess.upsert(Preference(Preference.SYNC_ACCOUNT_UID, uid))
        }
    }

    /**
     * The document ID of the account's Favorites (`users/{uid}.favoritesPlaylistId`), choosing one
     * if the account doesn't have one yet. A transaction, so two devices syncing for the first time
     * agree on one. Needs the server, so it retries until it's reached.
     */
    private suspend fun resolveFavoritesId(uid: String): String {
        val firestore = Firebase.firestore
        val user = firestore.collection(RemotePlaylists.USERS_COLLECTION).document(uid)
        var retryDelay = FAVORITES_RETRY_MIN_MS
        while (true) {
            try {
                return firestore.runTransaction { transaction ->
                    transaction.get(user).getString(RemotePlaylists.FAVORITES_ID_FIELD)
                        ?: RemotePlaylists.newId().also { id ->
                            transaction.set(user, mapOf(RemotePlaylists.FAVORITES_ID_FIELD to id), SetOptions.merge())
                        }
                }.await()
            } catch (ex: CancellationException) {
                throw ex
            } catch (ex: Exception) {
                Log.w(TAG, "Couldn't load the account's Favorites ID", ex)
                delay(retryDelay)
                retryDelay = (retryDelay * 2).coerceAtMost(FAVORITES_RETRY_MAX_MS)
            }
        }
    }

    private fun remoteSnapshots(query: Query): Flow<QuerySnapshot> = callbackFlow {
        // include metadata changes so the switch from cached to server data is seen even when the
        // documents themselves didn't change
        val registration = query.addSnapshotListener(MetadataChanges.INCLUDE) { snapshot, error ->
            if (error != null) {
                Log.w(TAG, "Couldn't load synced playlists", error)
            } else if (snapshot != null) {
                trySend(snapshot)
            }
        }
        awaitClose { registration.remove() }
    }

    private suspend fun reconcile(account: Account, snapshot: QuerySnapshot) = mutex.withLock {
        val remote = snapshot.documents.map { document ->
            RemotePlaylists.parseRemote(account.ids.toLocal(document.id), document.data.orEmpty())
        }
        val local = loadLocal()
        val lastSyncedHashes = dataAccess.getSyncStates().associate { state -> state.syncId to state.lastSyncedHash }

        for (action in PlaylistSync.plan(local, remote, lastSyncedHashes, rejectedHashes.toMap())) {
            try {
                perform(account, action)
            } catch (ex: CancellationException) {
                throw ex
            } catch (ex: Exception) {
                Log.w(TAG, "Couldn't sync playlist ${action.syncId}", ex)
            }
        }
    }

    private suspend fun loadLocal(): List<PlaylistSync.LocalPlaylist> {
        val userPlaylists = dataAccess.getSyncablePlaylists()
            .filter { playlist -> playlist.playlistId != Playlist.FAVORITES_PLAYLIST_ID && playlist.syncId.isNotBlank() }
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
        dataAccess.getOrderedEntriesInPlaylist(playlistId).map { entry -> PlaylistSync.Entry(entry.tabId, entry.transpose, entry.dateAdded) }

    private suspend fun perform(account: Account, action: Action) {
        when (action) {
            is Action.Upload -> {
                write(account, action.syncId, action.playlist.dateCreated, action.playlist.content)
                dataAccess.upsert(SyncState(action.syncId, action.playlist.content.hash))
            }
            is Action.ApplyRemote -> {
                dataAccess.applySyncedPlaylist(action.syncId, action.playlist.dateCreated, action.playlist.content)
                dataAccess.upsert(SyncState(action.syncId, action.playlist.content.hash))
            }
            is Action.Merge -> {
                dataAccess.applySyncedPlaylist(action.syncId, action.dateCreated, action.merged)
                write(account, action.syncId, action.dateCreated, action.merged)
                dataAccess.upsert(SyncState(action.syncId, action.merged.hash))
            }
            is Action.DeleteLocal -> {
                dataAccess.deleteSyncedPlaylist(action.syncId)
                dataAccess.deleteSyncState(action.syncId)
            }
            is Action.UploadDeletion -> {
                if (action.syncId == PlaylistSync.FAVORITES_SYNC_ID) return // Favorites can't be deleted
                val tombstone = RemotePlaylists.tombstone(account.uid) + (RemotePlaylists.UPDATED_AT_FIELD to FieldValue.serverTimestamp())
                val remoteId = account.ids.toRemote(action.syncId)
                account.collection.document(remoteId).set(tombstone, SetOptions.merge()).addOnFailureListener { ex ->
                    Log.w(TAG, "Couldn't delete synced playlist ${action.syncId}", ex)
                }
                dataAccess.deleteSyncState(action.syncId)
            }
            is Action.MarkSynced -> dataAccess.upsert(SyncState(action.syncId, action.hash))
            is Action.Forget -> dataAccess.deleteSyncState(action.syncId)
        }
    }

    /**
     * Write a playlist to the account. It's merged into the document so its visibility is kept. The
     * write isn't awaited: Firestore applies it to its cache right away and sends it when online,
     * which can be much later.
     */
    private suspend fun write(account: Account, syncId: String, dateCreated: Long, content: PlaylistSync.Content) {
        val names = dataAccess.loadTabNames(content.entries.map { it.tabId })
        val document = RemotePlaylists.document(account.uid, dateCreated, content, names) +
            (RemotePlaylists.UPDATED_AT_FIELD to FieldValue.serverTimestamp())
        rejectedHashes.remove(syncId)
        account.collection.document(account.ids.toRemote(syncId)).set(document, SetOptions.merge()).addOnFailureListener { ex ->
            // Rejected (for example Pro just ended). Firestore rolls the write back, which starts
            // another sync, so remember not to write this content again until the playlist changes.
            // Forget the sync state so the next sync merges this playlist rather than treating the
            // account's older copy as newer.
            rejectedHashes[syncId] = content.hash
            Log.w(TAG, "Couldn't upload playlist $syncId", ex)
            scope.launch { mutex.withLock { dataAccess.deleteSyncState(syncId) } }
        }
    }

    companion object {
        private const val LOCAL_CHANGE_DEBOUNCE_MS = 1000L
        private const val FAVORITES_RETRY_MIN_MS = 5_000L
        private const val FAVORITES_RETRY_MAX_MS = 5 * 60_000L
    }
}
