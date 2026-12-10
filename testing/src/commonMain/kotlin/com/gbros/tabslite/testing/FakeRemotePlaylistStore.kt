package com.gbros.tabslite.testing

import kotlin.concurrent.Volatile
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

import com.gbros.tabslite.data.sync.PlaylistSync
import com.gbros.tabslite.data.sync.RemotePlaylistStore
import com.gbros.tabslite.data.sync.RemotePlaylists
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map

/**
 * An in-memory stand-in for the server's synced and shared playlists (`playlists/{id}` and
 * `users/{uid}`). Like [FakeTabsBackend] it behaves like the real server rather than recording
 * calls, so tests can check what the account's other devices (or the website) would see with
 * [playlistTitles], and change things from elsewhere with [createOnAnotherDevice] and
 * [shareFromAnotherAccount].
 */
class FakeRemotePlaylistStore : RemotePlaylistStore {

    /**
     * The user the server sees as signed in, or null if nobody is. Set by [TestApp.signIn].
     */
    @Volatile
    var signedInUid: String? = null

    /**
     * The playlist documents by ID
     */
    private val documents = MutableStateFlow<Map<String, Map<String, Any?>>>(emptyMap())
    private val favoritesIds = mutableMapOf<String, String>()  // uid to the ID of its Favorites
    private val favoritesLock = Mutex()
    private var serverTime = 1_800_000_000_000L

    //#region what other devices see, and do

    /**
     * The titles of the playlists [uid]'s account has, as its other devices and the website see
     * them: not deleted, and not Favorites
     */
    fun playlistTitles(uid: String): Set<String> = ownedBy(uid)
        .filter { (id, fields) -> id != favoritesIds[uid] && fields["deleted"] != true }
        .map { (_, fields) -> fields["title"] as String }
        .toSet()

    /**
     * Another of [uid]'s devices creates a playlist named [title] holding [tabIds]
     */
    fun createOnAnotherDevice(uid: String, title: String, tabIds: List<String>) {
        val id = RemotePlaylists.newId()
        val entries = tabIds.mapIndexed { index, tabId -> PlaylistSync.Entry(tabId, transpose = 0, dateAdded = index.toLong()) }
        write(id, RemotePlaylists.document(uid, dateCreated = serverTime, PlaylistSync.contentOf(id, title, "", entries), emptyMap()))
    }

    /**
     * Someone else ([ownerUid]) shares a playlist named [title] holding these songs, by tab ID
     *
     * @return the ID it's shared with, as in its link
     */
    fun shareFromAnotherAccount(ownerUid: String, title: String, songs: Map<String, Pair<String, String>>): String {
        val id = RemotePlaylists.newId()
        val entries = songs.keys.mapIndexed { index, tabId -> PlaylistSync.Entry(tabId, transpose = 0, dateAdded = index.toLong()) }
        val content = PlaylistSync.contentOf(id, title, "", entries)
        write(id, RemotePlaylists.document(ownerUid, dateCreated = serverTime, content, songs) + (RemotePlaylists.VISIBILITY_FIELD to RemotePlaylists.LINK))
        return id
    }

    /**
     * The owner of the playlist shared as [id] stops sharing it
     */
    fun stopSharingFromAnotherAccount(id: String) = write(id, mapOf(RemotePlaylists.VISIBILITY_FIELD to RemotePlaylists.PRIVATE))

    //#endregion

    //#region RemotePlaylistStore

    override fun observeOwned(uid: String): Flow<RemotePlaylistStore.Snapshot> = documents
        .map { all -> all.filterValues { fields -> fields[RemotePlaylists.OWNER_FIELD] == uid } }
        .distinctUntilChanged()
        .map { owned -> RemotePlaylistStore.Snapshot(owned.map { (id, fields) -> RemotePlaylistStore.Document(id, fields) }, isFromCache = false) }

    override fun observeShared(uid: String): Flow<Set<String>> = documents
        .map { all ->
            all.filterValues { fields -> fields[RemotePlaylists.OWNER_FIELD] == uid && fields[RemotePlaylists.VISIBILITY_FIELD] == RemotePlaylists.LINK }.keys
        }
        .distinctUntilChanged()

    override suspend fun getOrCreateFavoritesId(uid: String, newId: () -> String): String = favoritesLock.withLock { favoritesIds.getOrPut(uid, newId) }

    override fun merge(id: String, fields: Map<String, Any>, onRejected: (Exception) -> Unit) = write(id, fields)

    override suspend fun mergeAndWait(id: String, fields: Map<String, Any>) = write(id, fields)

    override suspend fun update(id: String, field: String, value: Any) {
        check(id in documents.value) { "No document $id to update" }
        write(id, mapOf(field to value), updateTime = false)
    }

    override suspend fun existsOnServer(id: String): Boolean = id in documents.value

    override suspend fun read(id: String): Map<String, Any?>? {
        val fields = documents.value[id] ?: return null
        // the rules only let others read a playlist while it's shared
        val mayRead = fields[RemotePlaylists.OWNER_FIELD] == signedInUid || fields[RemotePlaylists.VISIBILITY_FIELD] == RemotePlaylists.LINK
        return if (mayRead) fields else null
    }

    //#endregion

    private fun ownedBy(uid: String) = documents.value.filterValues { fields -> fields[RemotePlaylists.OWNER_FIELD] == uid }

    @Synchronized
    private fun write(id: String, fields: Map<String, Any?>, updateTime: Boolean = true) {
        val time = if (updateTime) mapOf(RemotePlaylists.UPDATED_AT_FIELD to ++serverTime) else emptyMap()
        documents.value += id to (documents.value[id].orEmpty() + fields + time)
    }
}
