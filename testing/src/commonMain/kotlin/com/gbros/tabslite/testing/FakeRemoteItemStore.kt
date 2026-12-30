package com.gbros.tabslite.testing

import com.gbros.tabslite.data.sync.RemoteItemStore
import com.gbros.tabslite.data.sync.RemotePlaylistStore
import com.gbros.tabslite.data.sync.RemotePlaylists
import com.gbros.tabslite.utilities.AccessDeniedException
import kotlin.concurrent.Volatile
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map

/** An in-memory stand-in for one kind of the accounts' items on the server, so tests see what the user's other devices do */
abstract class FakeRemoteItemStore : RemoteItemStore {
    /** Each account's documents, tombstones included, by uid and then ID */
    private val documents = MutableStateFlow<Map<String, Map<String, Map<String, Any?>>>>(emptyMap())

    /** Whether the server refuses this device's writes, as when Pro has ended */
    @Volatile
    var refuseWrites: Boolean = false

    /** Throws if the rules refuse to write [fields] */
    protected abstract fun checkRules(fields: Map<String, Any?>)

    /** [uid]'s documents that aren't tombstones, by ID */
    protected fun live(uid: String): Map<String, Map<String, Any?>> = documents.value[uid].orEmpty().filterValues { it[RemotePlaylists.DELETED_FIELD] == false }

    /** Merges [fields] into a document as the server does, checking what the rules check */
    protected fun write(uid: String, id: String, fields: Map<String, Any?>) {
        check(RemotePlaylists.isId(id)) { "The rules refuse the ID $id" }
        checkRules(fields)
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
