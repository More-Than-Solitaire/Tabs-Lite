package com.gbros.tabslite.testing

import com.gbros.tabslite.data.search.SavedSearch
import com.gbros.tabslite.data.sync.RemotePlaylistStore
import com.gbros.tabslite.data.sync.RemotePlaylists
import com.gbros.tabslite.data.sync.RemoteSavedSearchStore
import com.gbros.tabslite.data.sync.RemoteSavedSearches
import com.gbros.tabslite.utilities.AccessDeniedException
import kotlin.concurrent.Volatile
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map

/** An in-memory stand-in for the accounts' saved searches on the server, so tests see what the user's other devices do */
class FakeRemoteSavedSearchStore : RemoteSavedSearchStore {
    /** Each account's documents, tombstones included, by uid and then ID */
    private val documents = MutableStateFlow<Map<String, Map<String, Map<String, Any?>>>>(emptyMap())

    /** Whether the server refuses this device's writes, as when Pro has ended */
    @Volatile
    var refuseWrites: Boolean = false

    /** The [uid]'s saved searches that aren't deleted, by ID */
    fun searches(uid: String): Map<String, SavedSearch> = live(uid).mapValues { (id, fields) ->
        RemoteSavedSearches.apply(RemoteSavedSearches.parse(id, fields).content, SavedSearch(syncId = id, name = null, dateCreated = 0))
    }

    /** Another of [uid]'s devices saves [search], replacing any with its sync ID */
    fun saveOnAnotherDevice(uid: String, search: SavedSearch) =
        write(uid, search.syncId, RemoteSavedSearches.document(search.dateCreated, RemoteSavedSearches.contentOf(search)))

    /** Another of [uid]'s devices deletes the saved search [id] */
    fun deleteOnAnotherDevice(uid: String, id: String) = write(uid, id, RemoteSavedSearches.tombstone())

    /** [uid]'s documents that aren't tombstones */
    private fun live(uid: String) = documents.value[uid].orEmpty().filterValues { it[RemotePlaylists.DELETED_FIELD] == false }

    /** Merges [fields] into a document as the server does, checking what the rules check */
    private fun write(uid: String, id: String, fields: Map<String, Any?>) {
        check(RemotePlaylists.isId(id)) { "The rules refuse the ID $id" }
        check((fields["name"] as String).length <= SavedSearch.MAX_NAME_LENGTH) { "The rules refuse the name" }
        check((fields["query"] as String).length <= SavedSearch.MAX_QUERY_LENGTH) { "The rules refuse the query" }
        check(fields["recent"] in listOf("", "opened", "played")) { "The rules refuse ${fields["recent"]}" }
        val account = documents.value[uid].orEmpty()
        documents.value += uid to account + (id to account[id].orEmpty() + fields)
    }

    override fun observe(uid: String): Flow<RemotePlaylistStore.Snapshot> = documents.map { live(uid) }.distinctUntilChanged()
        .map { live -> RemotePlaylistStore.Snapshot(live.map { (id, fields) -> RemotePlaylistStore.Document(id, fields) }, isFromCache = false) }

    override suspend fun read(uid: String, id: String): Map<String, Any?>? = documents.value[uid]?.get(id)

    override suspend fun mergeIfUnchanged(uid: String, id: String, fields: Map<String, Any>, unchanged: (current: Map<String, Any?>?) -> Boolean): Boolean {
        if (refuseWrites) throw AccessDeniedException("Fake server: refused", null)
        if (!unchanged(documents.value[uid]?.get(id))) return false
        write(uid, id, fields)
        return true
    }
}
