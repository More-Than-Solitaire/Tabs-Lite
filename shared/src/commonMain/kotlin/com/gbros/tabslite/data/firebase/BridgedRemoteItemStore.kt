package com.gbros.tabslite.data.firebase

import com.gbros.tabslite.data.sync.RemoteItemStore
import com.gbros.tabslite.data.sync.RemoteItems
import com.gbros.tabslite.data.sync.RemotePlaylistStore
import com.gbros.tabslite.data.sync.RemotePlaylists
import kotlinx.coroutines.flow.Flow

/** The accounts' [items] over [FirestoreBridge], for the editions with accounts */
class BridgedRemoteItemStore(private val firestore: FirestoreBridge, private val items: RemoteItems) : RemoteItemStore {
    /** The path of [uid]'s item [id] */
    private fun path(uid: String, id: String) = "${items.collection(uid)}/$id"

    override fun observe(uid: String): Flow<RemotePlaylistStore.Snapshot> = firestore.observeSynced(
        // tombstones stay in the account for good: the syncer reads the ones it needs by ID
        FirestoreQuery(items.collection(uid), FirestoreFilter.EqualTo(RemotePlaylists.DELETED_FIELD, false), limit = items.maxSynced),
        what = items.label,
    )

    override suspend fun read(uid: String, id: String): Map<String, Any?>? = firestoreCall { firestore.get(path(uid, id), serverOnly = true)?.fields }

    override suspend fun mergeIfUnchanged(uid: String, id: String, fields: Map<String, Any>, unchanged: (current: Map<String, Any?>?) -> Boolean): Boolean =
        firestore.mergeIfUnchanged(path(uid, id), fields, unchanged)
}
