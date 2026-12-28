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

    /** The path of playlist [id]'s invite with [secret] */
    private fun invite(id: String, secret: String) = "${playlist(id)}/${SharingRules.INVITES_COLLECTION}/$secret"

    /** The path of playlist [id]'s collection of access records */
    private fun access(id: String) = "${playlist(id)}/${SharingRules.ACCESS_COLLECTION}"

    /** The path of playlist [id]'s collection of invites */
    private fun invites(id: String) = "${playlist(id)}/${SharingRules.INVITES_COLLECTION}"

    override suspend fun readInvite(id: String, secret: String): SharingRules.Invite? = firestoreCall {
        SharingRules.parseInvite(firestore.get(invite(id, secret), serverOnly = true)?.fields)
    }

    override suspend fun createInvite(id: String, secret: String, invite: SharingRules.Invite) = firestoreCall {
        firestore.set(invite(id, secret), mapOf("by" to invite.by, "expiresAt" to FirestoreFieldValue.Timestamp(invite.expiresAtMs)))
    }

    override suspend fun join(id: String, uid: String, access: Map<String, Any>) = firestoreCall {
        firestore.batch(
            FirestoreWrite.Set("${access(id)}/$uid", access + ("joinedAt" to FirestoreFieldValue.ServerTimestamp), merge = false),
            FirestoreWrite.Update(playlist(id), mapOf(SharingRules.MEMBERS_FIELD to FirestoreFieldValue.ArrayUnion(listOf(uid)))),
        )
    }

    override suspend fun removeMember(id: String, uid: String) = firestoreCall {
        firestore.batch(
            FirestoreWrite.Update(playlist(id), mapOf(SharingRules.MEMBERS_FIELD to FirestoreFieldValue.ArrayRemove(listOf(uid)))),
            FirestoreWrite.Delete("${access(id)}/$uid"),
        )
    }

    override suspend fun hasLiveInvites(id: String, nowMs: Long): Boolean = firestoreCall {
        val query = FirestoreQuery(invites(id), BridgedTabsBackend.liveInvites(nowMs), limit = 1)
        firestore.get(query, serverOnly = true).documents.isNotEmpty()
    }

    override suspend fun cancelLiveInvites(id: String, nowMs: Long) = firestoreCall {
        // a page at a time, deleted in batches small enough for the rules, which read the playlist for each
        val query = FirestoreQuery(invites(id), BridgedTabsBackend.liveInvites(nowMs), limit = BridgedTabsBackend.INVITES_PER_QUERY)
        do {
            val found = firestore.get(query, serverOnly = true).documents
            for (chunk in found.chunked(BridgedTabsBackend.DELETE_BATCH_SIZE)) {
                firestore.batch(*chunk.map { FirestoreWrite.Delete("${invites(id)}/${it.id}") }.toTypedArray())
            }
        } while (found.size >= query.limit)
    }

    override suspend fun readAccess(id: String): List<SharingRules.Access> = firestoreCall {
        firestore.get(FirestoreQuery(access(id), BridgedTabsBackend.ALL_ACCESS, limit = SharingRules.MAX_MEMBERS), serverOnly = true).documents.map { SharingRules.parseAccess(it.id, it.fields) }
    }

    override suspend fun readAccess(id: String, uid: String): SharingRules.Access? = firestoreCall {
        firestore.get("${access(id)}/$uid", serverOnly = true)?.let { SharingRules.parseAccess(uid, it.fields) }
    }
}
