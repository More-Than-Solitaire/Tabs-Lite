package com.gbros.tabslite.data.firebase

import com.gbros.tabslite.data.sync.RemotePlaylistStore
import com.gbros.tabslite.data.sync.RemotePlaylists
import com.gbros.tabslite.data.sync.SharingRules
import kotlinx.coroutines.flow.Flow

/** [RemotePlaylistStore] over [FirestoreBridge], for the full edition on Android and iOS */
class BridgedRemotePlaylistStore(private val firestore: FirestoreBridge) : RemotePlaylistStore {
    /** The path of the synced playlist [id] */
    private fun playlist(id: String) = "${RemotePlaylists.COLLECTION}/$id"

    override fun observeOwned(uid: String): Flow<RemotePlaylistStore.Snapshot> = firestore.observeSynced(
        FirestoreQuery(
            RemotePlaylists.COLLECTION,
            FirestoreFilter.And(
                listOf(
                    FirestoreFilter.EqualTo(RemotePlaylists.OWNER_FIELD, uid),
                    // tombstones stay in the account for good: the syncer reads the ones it needs by ID
                    FirestoreFilter.EqualTo(RemotePlaylists.DELETED_FIELD, false),
                )
            ),
            limit = RemotePlaylists.MAX_PLAYLISTS,
        ),
        what = "playlist",
    )

    override suspend fun getOrCreateFavoritesId(uid: String, newId: () -> String): String =
        firestore.transaction("${RemotePlaylists.USERS_COLLECTION}/$uid") { user ->
            val existing = user?.fields?.get(RemotePlaylists.FAVORITES_ID_FIELD) as? String
            if (existing != null) {
                FirestoreTransactionWrite(merge = null, result = existing)
            } else {
                val id = newId()
                FirestoreTransactionWrite(merge = mapOf(RemotePlaylists.FAVORITES_ID_FIELD to id), result = id)
            }
        }

    override suspend fun mergeIfUnchanged(id: String, fields: Map<String, Any>, unchanged: (current: Map<String, Any?>?) -> Boolean): Boolean =
        firestore.mergeIfUnchanged(playlist(id), fields, unchanged)

    override suspend fun mergeAndWait(id: String, fields: Map<String, Any>) {
        firestore.set(playlist(id), fields.withServerUpdateTime(), merge = true)
    }

    override suspend fun update(id: String, field: String, value: Any) {
        firestore.update(playlist(id), mapOf(field to value))
    }

    override suspend fun existsOnServer(id: String): Boolean = firestore.get(playlist(id), serverOnly = true) != null

    override suspend fun read(id: String): Map<String, Any?>? = try {
        firestore.get(playlist(id), serverOnly = true)?.fields
    } catch (ex: FirebaseBridgeException) {
        // the rules only let others read a playlist while it's shared
        if (ex.code == FirebaseBridgeException.PERMISSION_DENIED) null else throw ex
    }

    /** The playlist [id], for sharing it with people */
    private fun shared(id: String) = SharedDocument(firestore, playlist(id), SharingRules.MEMBERS_FIELD, SharingRules.MAX_MEMBERS)

    override suspend fun readInvite(id: String, secret: String): SharingRules.Invite? = shared(id).readInvite(secret)

    override suspend fun createInvite(id: String, secret: String, invite: SharingRules.Invite) = shared(id).createInvite(secret, invite)

    override suspend fun join(id: String, uid: String, access: Map<String, Any>) = shared(id).join(uid, access)

    override suspend fun removeMember(id: String, uid: String) = shared(id).removeMember(uid)

    override suspend fun hasLiveInvites(id: String, nowMs: Long): Boolean = shared(id).hasLiveInvites(nowMs)

    override suspend fun cancelLiveInvites(id: String, nowMs: Long) = shared(id).cancelLiveInvites(nowMs)

    override suspend fun readAccess(id: String): List<SharingRules.Access> = shared(id).readAccess()

    override suspend fun readAccess(id: String, uid: String): SharingRules.Access? = shared(id).readAccess(uid)
}
