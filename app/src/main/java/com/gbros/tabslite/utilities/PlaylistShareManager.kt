package com.gbros.tabslite.utilities

import android.util.Log
import com.gbros.tabslite.data.AccountRepository
import com.gbros.tabslite.data.DataAccess
import com.gbros.tabslite.data.playlist.Playlist
import com.gbros.tabslite.data.sync.SharedPlaylist
import com.google.firebase.Firebase
import com.google.firebase.firestore.DocumentSnapshot
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.Source
import com.google.firebase.firestore.firestore
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import kotlinx.coroutines.tasks.await
import kotlinx.coroutines.withTimeout

/**
 * Publishes read-only snapshots of playlists that Tabs Lite Plus subscribers share with a link
 * (`sharedPlaylists/{shareId}`), keeps them up to date, and loads snapshots shared by others.
 *
 * The account's published snapshots are found by querying for its `ownerUid`, so every signed-in
 * device knows which playlists are shared without storing anything locally. While Plus is active,
 * [PlaylistSyncManager] calls [republish] after each sync so the snapshots follow playlist edits.
 */
object PlaylistShareManager {
    private lateinit var account: AccountRepository
    private const val WRITE_TIMEOUT_MS = 15_000L

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val collection get() = Firebase.firestore.collection(SharedPlaylist.COLLECTION)
    private var started = false

    private val _published = MutableStateFlow<List<SharedPlaylist.Published>>(emptyList())

    /**
     * The snapshots the signed-in account has published. Empty when signed out.
     */
    val published: StateFlow<List<SharedPlaylist.Published>> = _published.asStateFlow()

    /**
     * Thrown when a playlist couldn't be shared or unshared; the message is shown to the user
     */
    class ShareException(message: String, cause: Throwable? = null) : Exception(message, cause)

    /**
     * Watch the signed-in account's published snapshots. Safe to call more than once.
     */
    fun start(account: AccountRepository) {
        this.account = account
        if (started) return
        started = true

        scope.launch {
            account.currentUser.map { user -> user?.uid }.distinctUntilChanged().collectLatest { uid ->
                _published.value = emptyList()
                if (uid != null) {
                    publishedBy(uid).collect { _published.value = it }
                }
            }
        }
    }

    private fun publishedBy(uid: String): Flow<List<SharedPlaylist.Published>> = callbackFlow {
        val registration = collection.whereEqualTo("ownerUid", uid).addSnapshotListener { snapshot, error ->
            if (error != null) {
                Log.w(TAG, "Couldn't load shared playlists", error)
            } else if (snapshot != null) {
                trySend(snapshot.documents.mapNotNull { document ->
                    val syncId = document.getString("syncId") ?: return@mapNotNull null
                    SharedPlaylist.Published(document.id, syncId, document.getString("hash").orEmpty())
                })
            }
        }
        awaitClose { registration.remove() }
    }

    /**
     * The share ID a playlist is published under, or null if it isn't shared
     */
    fun shareIdFor(syncId: String): Flow<String?> =
        published.map { shares -> shares.firstOrNull { it.syncId == syncId }?.shareId }.distinctUntilChanged()

    /**
     * Publish a playlist, or return its existing link if it's already shared. Waits for the server
     * to accept the snapshot, so the link works as soon as it's returned.
     *
     * @return The link to the shared playlist
     * @throws ShareException if it couldn't be shared
     */
    suspend fun share(dataAccess: DataAccess, playlistId: Int): String {
        val uid = account.currentUser.value?.uid ?: throw ShareException("Sign in to share playlists")
        if (!account.isPlus.value) throw ShareException("Sharing playlists needs Tabs Lite Plus")
        val playlist = dataAccess.getPlaylist(playlistId)
        published.value.firstOrNull { it.syncId == playlist.syncId }?.let { return SharedPlaylist.link(it.shareId) }

        val document = collection.document()
        val data = toDocument(snapshotOf(dataAccess, playlist)) + mapOf("ownerUid" to uid, "syncId" to playlist.syncId)
        try {
            withTimeout(WRITE_TIMEOUT_MS) { document.set(data).await() }
        } catch (ex: Exception) {
            Log.w(TAG, "Couldn't share playlist ${playlist.syncId}", ex)
            throw ShareException("Couldn't share the playlist. Check your internet connection and try again.", ex)
        }
        return SharedPlaylist.link(document.id)
    }

    /**
     * Stop sharing a playlist: its published snapshots are deleted and their links stop working
     *
     * @throws ShareException if it couldn't be unshared
     */
    suspend fun stopSharing(syncId: String) {
        try {
            withTimeout(WRITE_TIMEOUT_MS) {
                for (share in published.value.filter { it.syncId == syncId }) {
                    collection.document(share.shareId).delete().await()
                }
            }
        } catch (ex: Exception) {
            Log.w(TAG, "Couldn't stop sharing playlist $syncId", ex)
            throw ShareException("Couldn't stop sharing the playlist. Check your internet connection and try again.", ex)
        }
    }

    /**
     * Delete the snapshots of a playlist that was deleted. Not awaited: Firestore sends it when online.
     */
    fun deleteSharesOf(syncId: String) {
        for (share in published.value.filter { it.syncId == syncId }) {
            collection.document(share.shareId).delete().addOnFailureListener { ex ->
                Log.w(TAG, "Couldn't delete the shared copy of playlist $syncId", ex)
            }
        }
    }

    /**
     * Update every published snapshot whose playlist changed on this device. Writes aren't awaited:
     * Firestore applies them to its cache right away and sends them when online.
     */
    suspend fun republish(dataAccess: DataAccess) {
        val shares = published.value
        if (shares.isEmpty()) return
        val sharedSyncIds = shares.map { it.syncId }.toSet()
        val local = dataAccess.getSyncablePlaylists()
            .filter { it.syncId in sharedSyncIds }
            .associate { playlist -> playlist.syncId to snapshotOf(dataAccess, playlist) }

        for ((shareId, snapshot) in SharedPlaylist.planRepublish(shares, local)) {
            // update() keeps ownerUid and syncId, and fails rather than recreating a deleted share
            collection.document(shareId).update(toDocument(snapshot)).addOnFailureListener { ex ->
                Log.w(TAG, "Couldn't update shared playlist $shareId", ex)
            }
        }
    }

    /**
     * Load a playlist someone shared
     *
     * @return The snapshot, or null if there's no such shared playlist (or it was unshared)
     * @throws Exception if it couldn't be loaded
     */
    suspend fun load(shareId: String): SharedPlaylist.Snapshot? {
        val document = collection.document(shareId).get(Source.SERVER).await()
        return if (document.exists()) parse(document) else null
    }

    private suspend fun snapshotOf(dataAccess: DataAccess, playlist: Playlist): SharedPlaylist.Snapshot {
        val entries = dataAccess.getOrderedEntriesInPlaylist(playlist.playlistId)
        val names = entries.map { it.tabId }.distinct().chunked(500)
            .flatMap { chunk -> dataAccess.getTabNames(chunk) }
            .associateBy { it.tabId }
        return SharedPlaylist.Snapshot(
            title = playlist.title,
            description = playlist.description,
            entries = entries.map { entry ->
                val name = names[entry.tabId]
                SharedPlaylist.Entry(entry.tabId, entry.transpose, name?.songName.orEmpty(), name?.artistName.orEmpty())
            },
        )
    }

    private fun toDocument(snapshot: SharedPlaylist.Snapshot): Map<String, Any> = mapOf(
        "title" to snapshot.title,
        "description" to snapshot.description,
        "entries" to snapshot.entries.map { entry ->
            mapOf("tabId" to entry.tabId, "transpose" to entry.transpose, "songName" to entry.songName, "artistName" to entry.artistName)
        },
        "hash" to snapshot.hash,
        "updatedAt" to FieldValue.serverTimestamp(),
    )

    private fun parse(document: DocumentSnapshot): SharedPlaylist.Snapshot {
        val entries = (document.get("entries") as? List<*>).orEmpty().mapNotNull { item ->
            val fields = item as? Map<*, *> ?: return@mapNotNull null
            val tabId = fields["tabId"] as? String ?: return@mapNotNull null
            SharedPlaylist.Entry(
                tabId = tabId,
                transpose = (fields["transpose"] as? Number)?.toInt() ?: 0,
                songName = fields["songName"] as? String ?: "",
                artistName = fields["artistName"] as? String ?: "",
            )
        }
        return SharedPlaylist.Snapshot(document.getString("title").orEmpty(), document.getString("description").orEmpty(), entries)
    }
}
