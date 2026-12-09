package com.gbros.tabslite.data.sync

import android.util.Log
import com.gbros.tabslite.data.AccountRepository
import com.gbros.tabslite.data.DataAccess
import com.gbros.tabslite.utilities.TAG
import com.google.firebase.Firebase
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.FirebaseFirestoreException
import com.google.firebase.firestore.SetOptions
import com.google.firebase.firestore.Source
import com.google.firebase.firestore.firestore
import kotlinx.coroutines.CoroutineScope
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
 * Shares Tabs Lite Pro subscribers' playlists with a link, and loads playlists shared by others.
 * Sharing a playlist sets the visibility of its synced document (`playlists/{id}`, see
 * [RemotePlaylists]) to [RemotePlaylists.LINK], so the link always shows the current playlist.
 *
 * The account's shared playlists are found by querying for its `ownerUid`, so every signed-in
 * device knows which playlists are shared without storing anything locally. Favorites can't be
 * shared. Owned by [com.gbros.tabslite.data.PlaylistRepository].
 */
class PlaylistSharing(private val dataAccess: DataAccess, private val account: AccountRepository, private val scope: CoroutineScope) {
    private val collection get() = Firebase.firestore.collection(RemotePlaylists.COLLECTION)
    private var started = false

    private val _shared = MutableStateFlow<Set<String>>(emptySet())

    /**
     * The sync IDs of the playlists the signed-in account shares. Empty when signed out.
     */
    val shared: StateFlow<Set<String>> = _shared.asStateFlow()

    /**
     * Watch the signed-in account's shared playlists. Safe to call more than once.
     */
    fun start() {
        if (started) return
        started = true

        scope.launch {
            account.currentUser.map { user -> user?.uid }.distinctUntilChanged().collectLatest { uid ->
                _shared.value = emptySet()
                if (uid != null) {
                    sharedBy(uid).collect { _shared.value = it }
                }
            }
        }
    }

    private fun sharedBy(uid: String): Flow<Set<String>> = callbackFlow {
        val query = collection
            .whereEqualTo(RemotePlaylists.OWNER_FIELD, uid)
            .whereEqualTo(RemotePlaylists.VISIBILITY_FIELD, RemotePlaylists.LINK)
        val registration = query.addSnapshotListener { snapshot, error ->
            if (error != null) {
                Log.w(TAG, "Couldn't load shared playlists", error)
            } else if (snapshot != null) {
                trySend(snapshot.documents.map { document -> document.id }.toSet())
            }
        }
        awaitClose { registration.remove() }
    }

    /**
     * Whether a playlist is shared
     */
    fun isShared(syncId: String): Flow<Boolean> = shared.map { syncId in it }.distinctUntilChanged()

    /**
     * Share a playlist, or return its link if it's already shared. Waits for the server to accept
     * the change, so the link works as soon as it's returned.
     *
     * @return The link to the shared playlist
     * @throws ShareException if it couldn't be shared
     */
    suspend fun share(playlistId: Int): String {
        val uid = account.currentUser.value?.uid ?: throw ShareException("Sign in to share playlists")
        if (!account.isPlus.value) throw ShareException("Sharing playlists needs Tabs Lite Pro")
        val playlist = dataAccess.getPlaylist(playlistId)
        if (playlist.syncId == PlaylistSync.FAVORITES_SYNC_ID || !RemotePlaylists.isId(playlist.syncId)) {
            throw ShareException("This playlist can't be shared")
        }
        val link = SharedPlaylist.link(playlist.syncId)
        if (playlist.syncId in shared.value) return link

        val document = collection.document(playlist.syncId)
        try {
            withTimeout(WRITE_TIMEOUT_MS) {
                if (document.get(Source.SERVER).await().exists()) {
                    document.update(RemotePlaylists.VISIBILITY_FIELD, RemotePlaylists.LINK).await()
                } else {
                    // not synced to the account yet: upload it now, shared
                    val entries = dataAccess.getOrderedEntriesInPlaylist(playlistId)
                        .map { entry -> PlaylistSync.Entry(entry.tabId, entry.transpose, entry.dateAdded) }
                    val content = PlaylistSync.contentOf(playlist.syncId, playlist.title, playlist.description, entries)
                    val data = RemotePlaylists.document(uid, playlist.dateCreated, content, dataAccess.loadTabNames(entries.map { it.tabId })) +
                        mapOf(RemotePlaylists.VISIBILITY_FIELD to RemotePlaylists.LINK, RemotePlaylists.UPDATED_AT_FIELD to FieldValue.serverTimestamp())
                    document.set(data, SetOptions.merge()).await()
                }
            }
        } catch (ex: Exception) {
            Log.w(TAG, "Couldn't share playlist ${playlist.syncId}", ex)
            throw ShareException("Couldn't share the playlist. Check your internet connection and try again.", ex)
        }
        return link
    }

    /**
     * Stop sharing a playlist, so its link stops working
     *
     * @throws ShareException if it couldn't be unshared
     */
    suspend fun stopSharing(syncId: String) {
        if (syncId !in shared.value) return
        try {
            withTimeout(WRITE_TIMEOUT_MS) {
                collection.document(syncId).update(RemotePlaylists.VISIBILITY_FIELD, RemotePlaylists.PRIVATE).await()
            }
        } catch (ex: Exception) {
            Log.w(TAG, "Couldn't stop sharing playlist $syncId", ex)
            throw ShareException("Couldn't stop sharing the playlist. Check your internet connection and try again.", ex)
        }
    }

    /**
     * Load a playlist someone shared
     *
     * @return The playlist, or null if there's no such shared playlist (or it was unshared)
     * @throws Exception if it couldn't be loaded
     */
    suspend fun load(shareId: String): SharedPlaylist.Snapshot? {
        if (!RemotePlaylists.isId(shareId)) return null
        val document = try {
            collection.document(shareId).get(Source.SERVER).await()
        } catch (ex: FirebaseFirestoreException) {
            // the rules only let others read a playlist while it's shared
            if (ex.code == FirebaseFirestoreException.Code.PERMISSION_DENIED) return null
            throw ex
        }
        return document.data?.let(RemotePlaylists::parseShared)
    }

    companion object {
        private const val WRITE_TIMEOUT_MS = 15_000L
    }
}

/**
 * The song and artist name of each of these tabs that's on the device, by tab ID
 */
internal suspend fun DataAccess.loadTabNames(tabIds: Collection<String>): Map<String, Pair<String, String>> =
    tabIds.distinct().chunked(500) // stay under SQLite's variable limit
        .flatMap { chunk -> getTabNames(chunk) }
        .associate { name -> name.tabId to (name.songName to name.artistName) }

/**
 * Thrown when a playlist couldn't be shared or unshared; the message is shown to the user
 */
class ShareException(message: String, cause: Throwable? = null) : Exception(message, cause)
