package com.gbros.tabslite.data.firebase

import com.gbros.tabslite.data.sync.RemotePlaylistStore
import com.gbros.tabslite.data.sync.RemotePlaylists
import com.gbros.tabslite.data.sync.RemoteTagStore
import com.gbros.tabslite.data.sync.RemoteTags
import kotlinx.coroutines.flow.Flow

/** [RemoteTagStore] over [FirestoreBridge], for the editions with accounts */
class BridgedRemoteTagStore(private val firestore: FirestoreBridge) : RemoteTagStore {
    /** The path of [uid]'s tag [id] */
    private fun tag(uid: String, id: String) = "${RemoteTags.collection(uid)}/$id"

    override fun observe(uid: String): Flow<RemotePlaylistStore.Snapshot> = firestore.observeSynced(
        // tombstones stay in the account for good: the syncer reads the ones it needs by ID
        FirestoreQuery(RemoteTags.collection(uid), FirestoreFilter.EqualTo(RemotePlaylists.DELETED_FIELD, false), limit = RemoteTags.MAX_SYNCED),
        what = "tag",
    )

    override suspend fun read(uid: String, id: String): Map<String, Any?>? = firestoreCall { firestore.get(tag(uid, id), serverOnly = true)?.fields }

    override suspend fun mergeIfUnchanged(uid: String, id: String, fields: Map<String, Any>, unchanged: (current: Map<String, Any?>?) -> Boolean): Boolean =
        firestore.mergeIfUnchanged(tag(uid, id), fields, unchanged)
}
