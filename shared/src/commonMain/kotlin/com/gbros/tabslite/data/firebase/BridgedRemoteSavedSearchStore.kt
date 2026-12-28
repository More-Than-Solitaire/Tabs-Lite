package com.gbros.tabslite.data.firebase

import com.gbros.tabslite.data.sync.RemotePlaylistStore
import com.gbros.tabslite.data.sync.RemotePlaylists
import com.gbros.tabslite.data.sync.RemoteSavedSearchStore
import com.gbros.tabslite.data.sync.RemoteSavedSearches
import kotlinx.coroutines.flow.Flow

/** [RemoteSavedSearchStore] over [FirestoreBridge], for the editions with accounts */
class BridgedRemoteSavedSearchStore(private val firestore: FirestoreBridge) : RemoteSavedSearchStore {
    /** The path of [uid]'s saved search [id] */
    private fun search(uid: String, id: String) = "${RemoteSavedSearches.collection(uid)}/$id"

    override fun observe(uid: String): Flow<RemotePlaylistStore.Snapshot> = firestore.observeSynced(
        // tombstones stay in the account for good: the syncer reads the ones it needs by ID
        FirestoreQuery(RemoteSavedSearches.collection(uid), FirestoreFilter.EqualTo(RemotePlaylists.DELETED_FIELD, false), limit = RemoteSavedSearches.MAX_SYNCED),
        what = "saved search",
    )

    override suspend fun read(uid: String, id: String): Map<String, Any?>? = firestoreCall { firestore.get(search(uid, id), serverOnly = true)?.fields }

    override suspend fun mergeIfUnchanged(uid: String, id: String, fields: Map<String, Any>, unchanged: (current: Map<String, Any?>?) -> Boolean): Boolean =
        firestore.mergeIfUnchanged(search(uid, id), fields, unchanged)
}
