package com.gbros.tabslite.data.firebase

import com.gbros.tabslite.data.sync.RemotePlaylistStore
import com.gbros.tabslite.data.sync.RemotePlaylists
import com.gbros.tabslite.data.sync.SharingRules
import com.gbros.tabslite.utilities.ErrorReports
import com.gbros.tabslite.utilities.TAG
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow

/** [RemotePlaylistStore] over [FirestoreBridge], for the full edition on Android and iOS */
class BridgedRemotePlaylistStore(private val firestore: FirestoreBridge) : RemotePlaylistStore {
    /** The path of the synced playlist [id] */
    private fun playlist(id: String) = "${RemotePlaylists.COLLECTION}/$id"

    override fun observeOwned(uid: String): Flow<RemotePlaylistStore.Snapshot> = callbackFlow {
        val query = FirestoreQuery(
            RemotePlaylists.COLLECTION,
            FirestoreFilter.And(
                listOf(
                    FirestoreFilter.EqualTo(RemotePlaylists.OWNER_FIELD, uid),
                    // tombstones stay in the account for good: the syncer reads the ones it needs by ID
                    FirestoreFilter.EqualTo(RemotePlaylists.DELETED_FIELD, false),
                )
            ),
            limit = RemotePlaylists.MAX_PLAYLISTS,
        )
        var listener: FirestoreListener? = null
        var stopped = false
        // so the switch from cached to server data is seen even when the documents didn't change
        listener = firestore.listenQuery(
            query,
            includeMetadataChanges = true,
            object : FirestoreQueryCallback {
                override fun onSnapshot(snapshot: FirestoreQuerySnapshot) {
                    if (stopped) return
                    if (!snapshot.isFromCache && snapshot.documents.size >= RemotePlaylists.MAX_PLAYLISTS) {
                        // playlists past the limit would look like ones the account doesn't have, and
                        // be uploaded again: stop, as the website does, and send nothing more
                        stopped = true
                        listener?.remove()
                        listener = null
                        ErrorReports.problem(TAG, "Too many playlists to sync (${snapshot.documents.size})", what = "playlist.listen")
                        return
                    }
                    val documents = snapshot.documents.map { RemotePlaylistStore.Document(it.id, it.fields) }
                    trySend(RemotePlaylistStore.Snapshot(documents, snapshot.isFromCache))
                }

                override fun onError(error: FirebaseBridgeError) {
                    // fail the flow, so whoever collects it (the syncer) retries
                    val ex = FirebaseBridgeException(error.code, error.message)
                    ErrorReports.unexpected(TAG, "Couldn't load synced playlists (${error.code})", ex, what = "playlist.listen")
                    close(ex)
                }
            },
        )
        // a listener can answer before it's returned
        if (stopped) {
            listener?.remove()
            listener = null
        }
        awaitClose { listener?.remove() }
    }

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

    override suspend fun mergeIfUnchanged(id: String, fields: Map<String, Any>, unchanged: (current: Map<String, Any?>?) -> Boolean): Boolean = firestoreCall {
        val result = firestore.transaction(playlist(id)) { current ->
            if (unchanged(current?.fields)) FirestoreTransactionWrite(merge = fields.withServerUpdateTime(), result = WRITTEN)
            else FirestoreTransactionWrite(merge = null, result = CONFLICT)
        }
        result == WRITTEN
    }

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

    /** These fields plus the server's time as [RemotePlaylists.UPDATED_AT_FIELD] */
    private fun Map<String, Any>.withServerUpdateTime(): Map<String, Any?> =
        this + (RemotePlaylists.UPDATED_AT_FIELD to FirestoreFieldValue.ServerTimestamp)

    private companion object {
        /** The transaction result when [mergeIfUnchanged] wrote its fields */
        const val WRITTEN = "written"
        /** The transaction result when [mergeIfUnchanged] found the playlist changed and wrote nothing */
        const val CONFLICT = "conflict"
    }
}
