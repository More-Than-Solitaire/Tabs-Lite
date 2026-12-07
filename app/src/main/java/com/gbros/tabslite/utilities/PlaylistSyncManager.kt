package com.gbros.tabslite.utilities

import android.util.Log
import com.gbros.tabslite.data.AccountRepository
import com.gbros.tabslite.data.DataAccess
import com.gbros.tabslite.data.Preference
import com.gbros.tabslite.data.playlist.Playlist
import com.gbros.tabslite.data.sync.PlaylistSync
import com.gbros.tabslite.data.sync.PlaylistSync.Action
import com.gbros.tabslite.data.sync.SyncState
import com.google.firebase.Firebase
import com.google.firebase.firestore.CollectionReference
import com.google.firebase.firestore.DocumentSnapshot
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.MetadataChanges
import com.google.firebase.firestore.QuerySnapshot
import com.google.firebase.firestore.firestore
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.FlowPreview
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.channels.awaitClose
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

/**
 * Keeps Favorites and user playlists in sync with the signed-in Tabs Lite Plus account
 * (`users/{uid}/playlists/{syncId}` in Firestore). Runs only while someone is signed in with Plus;
 * local playlists are never touched otherwise, and stay on the device when Plus ends.
 *
 * Whenever the account's playlists or the local ones change, every playlist is reconciled with
 * [PlaylistSync.plan] and the resulting actions are applied here. Firestore queues writes while
 * offline, so edits made offline are uploaded once the device reconnects.
 */
object PlaylistSyncManager {
    private const val LOCAL_CHANGE_DEBOUNCE_MS = 1000L

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val mutex = Mutex()
    private var started = false

    /**
     * Start syncing whenever a Plus account is signed in. Safe to call more than once.
     */
    fun start(dataAccess: DataAccess, account: AccountRepository) {
        if (started) return
        started = true

        scope.launch {
            combine(account.currentUser, account.isPlus) { user, plus -> if (plus) user?.uid else null }
                .distinctUntilChanged()
                .collectLatest { uid ->
                    // collectLatest cancels the previous account's sync when this changes
                    if (uid != null) syncAccount(dataAccess, uid)
                }
        }
    }

    @OptIn(FlowPreview::class)
    private suspend fun syncAccount(dataAccess: DataAccess, uid: String) {
        resetIfAccountChanged(dataAccess, uid)
        val collection = Firebase.firestore.collection("users").document(uid).collection("playlists")

        // Wait for the first snapshot from the server before doing anything: a cached snapshot can
        // be stale or incomplete, and reconciling against it could resurrect or drop playlists.
        val remote = remoteSnapshots(collection).dropWhile { snapshot -> snapshot.metadata.isFromCache }
        val localChanges = dataAccess.observePlaylistChanges().debounce(LOCAL_CHANGE_DEBOUNCE_MS)
        // shared playlists are republished after every sync, and whenever the account shares another one
        combine(remote, localChanges, PlaylistShareManager.published) { snapshot, _, _ -> snapshot }
            .conflate()
            .collect { snapshot ->
                try {
                    reconcile(dataAccess, collection, snapshot)
                    PlaylistShareManager.republish(dataAccess)
                } catch (ex: Exception) {
                    Log.w(TAG, "Playlist sync failed", ex)
                }
            }
    }

    /**
     * Forget what was synced with a previous account, so this device merges with the new account
     * instead of deleting playlists that are missing from it
     */
    private suspend fun resetIfAccountChanged(dataAccess: DataAccess, uid: String) = mutex.withLock {
        if (dataAccess.getPreferenceValue(Preference.SYNC_ACCOUNT_UID) != uid) {
            dataAccess.clearSyncStates()
            dataAccess.upsert(Preference(Preference.SYNC_ACCOUNT_UID, uid))
        }
    }

    private fun remoteSnapshots(collection: CollectionReference): Flow<QuerySnapshot> = callbackFlow {
        // include metadata changes so the switch from cached to server data is seen even when the
        // documents themselves didn't change
        val registration = collection.addSnapshotListener(MetadataChanges.INCLUDE) { snapshot, error ->
            if (error != null) {
                Log.w(TAG, "Couldn't load synced playlists", error)
            } else if (snapshot != null) {
                trySend(snapshot)
            }
        }
        awaitClose { registration.remove() }
    }

    private suspend fun reconcile(dataAccess: DataAccess, collection: CollectionReference, snapshot: QuerySnapshot) = mutex.withLock {
        val remote = snapshot.documents.mapNotNull { document -> parseRemote(document) }
        val local = loadLocal(dataAccess)
        val lastSyncedHashes = dataAccess.getSyncStates().associate { state -> state.syncId to state.lastSyncedHash }

        for (action in PlaylistSync.plan(local, remote, lastSyncedHashes)) {
            try {
                perform(dataAccess, collection, action)
            } catch (ex: Exception) {
                Log.w(TAG, "Couldn't sync playlist ${action.syncId}", ex)
            }
        }
    }

    private suspend fun loadLocal(dataAccess: DataAccess): List<PlaylistSync.LocalPlaylist> {
        val userPlaylists = dataAccess.getSyncablePlaylists()
            .filter { playlist -> playlist.playlistId != Playlist.FAVORITES_PLAYLIST_ID && playlist.syncId.isNotBlank() }
            .map { playlist ->
                PlaylistSync.LocalPlaylist(
                    syncId = playlist.syncId,
                    dateCreated = playlist.dateCreated,
                    content = PlaylistSync.contentOf(playlist.syncId, playlist.title, playlist.description, loadEntries(dataAccess, playlist.playlistId)),
                )
            }

        // Favorites always exists, even before its playlist row is created on first launch, so it's
        // never mistaken for deleted
        val favorites = PlaylistSync.LocalPlaylist(
            syncId = PlaylistSync.FAVORITES_SYNC_ID,
            dateCreated = 0L,
            content = PlaylistSync.contentOf(PlaylistSync.FAVORITES_SYNC_ID, "", "", loadEntries(dataAccess, Playlist.FAVORITES_PLAYLIST_ID)),
        )
        return userPlaylists + favorites
    }

    private suspend fun loadEntries(dataAccess: DataAccess, playlistId: Int): List<PlaylistSync.Entry> =
        dataAccess.getOrderedEntriesInPlaylist(playlistId).map { entry -> PlaylistSync.Entry(entry.tabId, entry.transpose, entry.dateAdded) }

    private fun parseRemote(document: DocumentSnapshot): PlaylistSync.RemotePlaylist? {
        if (document.id == Playlist.TOP_TABS_SYNC_ID) return null
        val entries = (document.get("entries") as? List<*>).orEmpty().mapNotNull { item ->
            val fields = item as? Map<*, *> ?: return@mapNotNull null
            val tabId = fields["tabId"] as? String ?: return@mapNotNull null
            PlaylistSync.Entry(
                tabId = tabId,
                transpose = (fields["transpose"] as? Number)?.toInt() ?: 0,
                dateAdded = (fields["dateAdded"] as? Number)?.toLong() ?: 0L,
            )
        }
        return PlaylistSync.RemotePlaylist(
            syncId = document.id,
            dateCreated = (document.get("dateCreated") as? Number)?.toLong() ?: 0L,
            deleted = document.getBoolean("deleted") ?: false,
            content = PlaylistSync.contentOf(document.id, document.getString("title").orEmpty(), document.getString("description").orEmpty(), entries),
        )
    }

    private suspend fun perform(dataAccess: DataAccess, collection: CollectionReference, action: Action) {
        when (action) {
            is Action.Upload -> {
                write(dataAccess, collection, action.syncId, action.playlist.dateCreated, action.playlist.content)
                dataAccess.upsert(SyncState(action.syncId, action.playlist.content.hash))
            }
            is Action.ApplyRemote -> {
                dataAccess.applySyncedPlaylist(action.syncId, action.playlist.dateCreated, action.playlist.content)
                dataAccess.upsert(SyncState(action.syncId, action.playlist.content.hash))
            }
            is Action.Merge -> {
                dataAccess.applySyncedPlaylist(action.syncId, action.dateCreated, action.merged)
                write(dataAccess, collection, action.syncId, action.dateCreated, action.merged)
                dataAccess.upsert(SyncState(action.syncId, action.merged.hash))
            }
            is Action.DeleteLocal -> {
                dataAccess.deleteSyncedPlaylist(action.syncId)
                dataAccess.deleteSyncState(action.syncId)
            }
            is Action.UploadDeletion -> {
                if (action.syncId == PlaylistSync.FAVORITES_SYNC_ID) return // Favorites can't be deleted
                val tombstone = mapOf(
                    "title" to "",
                    "description" to "",
                    "entries" to emptyList<Any>(),
                    "deleted" to true,
                    "updatedAt" to FieldValue.serverTimestamp(),
                )
                collection.document(action.syncId).set(tombstone).addOnFailureListener { ex ->
                    Log.w(TAG, "Couldn't delete synced playlist ${action.syncId}", ex)
                }
                PlaylistShareManager.deleteSharesOf(action.syncId)
                dataAccess.deleteSyncState(action.syncId)
            }
            is Action.MarkSynced -> dataAccess.upsert(SyncState(action.syncId, action.hash))
            is Action.Forget -> dataAccess.deleteSyncState(action.syncId)
        }
    }

    /**
     * Write a playlist to the account. The write isn't awaited: Firestore applies it to its cache
     * right away and sends it when online, which can be much later.
     */
    private fun write(dataAccess: DataAccess, collection: CollectionReference, syncId: String, dateCreated: Long, content: PlaylistSync.Content) {
        val document = mapOf(
            "title" to content.title,
            "description" to content.description,
            "dateCreated" to dateCreated,
            "updatedAt" to FieldValue.serverTimestamp(),
            "deleted" to false,
            "entries" to content.entries.map { entry ->
                mapOf("tabId" to entry.tabId, "transpose" to entry.transpose, "dateAdded" to entry.dateAdded)
            },
        )
        collection.document(syncId).set(document).addOnFailureListener { ex ->
            // Rejected (for example Plus just ended): forget the sync state so the next sync merges
            // this playlist rather than treating the account's older copy as newer.
            Log.w(TAG, "Couldn't upload playlist $syncId", ex)
            scope.launch { mutex.withLock { dataAccess.deleteSyncState(syncId) } }
        }
    }
}
