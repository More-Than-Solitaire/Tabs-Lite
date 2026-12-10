package com.gbros.tabslite.data.firebase

import com.gbros.tabslite.data.sync.RemotePlaylistStore
import com.gbros.tabslite.data.sync.RemotePlaylists
import com.gbros.tabslite.utilities.AppLog
import com.gbros.tabslite.utilities.TAG
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow

/**
 * [RemotePlaylistStore] over [FirestoreBridge], for the iOS app. The same queries and writes as the
 * Android app's `FirestoreRemotePlaylistStore`; keep the two in step.
 */
class BridgedRemotePlaylistStore(private val firestore: FirestoreBridge) : RemotePlaylistStore {
    private fun playlist(id: String) = "${RemotePlaylists.COLLECTION}/$id"

    override fun observeOwned(uid: String): Flow<RemotePlaylistStore.Snapshot> = callbackFlow {
        val query = FirestoreQuery(RemotePlaylists.COLLECTION, FirestoreFilter.EqualTo(RemotePlaylists.OWNER_FIELD, uid))
        // include metadata changes so the switch from cached to server data is seen even when the
        // documents themselves didn't change
        val listener = firestore.listenQuery(
            query,
            includeMetadataChanges = true,
            object : FirestoreQueryCallback {
                override fun onSnapshot(snapshot: FirestoreQuerySnapshot) {
                    val documents = snapshot.documents.map { RemotePlaylistStore.Document(it.id, it.fields) }
                    trySend(RemotePlaylistStore.Snapshot(documents, snapshot.isFromCache))
                }

                override fun onError(error: FirebaseBridgeError) {
                    AppLog.w(TAG, "Couldn't load synced playlists (${error.code})")
                }
            },
        )
        awaitClose { listener.remove() }
    }

    override fun observeShared(uid: String): Flow<Set<String>> = callbackFlow {
        val query = FirestoreQuery(
            RemotePlaylists.COLLECTION,
            FirestoreFilter.And(
                listOf(
                    FirestoreFilter.EqualTo(RemotePlaylists.OWNER_FIELD, uid),
                    FirestoreFilter.EqualTo(RemotePlaylists.VISIBILITY_FIELD, RemotePlaylists.LINK),
                ),
            ),
        )
        val listener = firestore.listenQuery(
            query,
            includeMetadataChanges = false,
            object : FirestoreQueryCallback {
                override fun onSnapshot(snapshot: FirestoreQuerySnapshot) {
                    trySend(snapshot.documents.map { it.id }.toSet())
                }

                override fun onError(error: FirebaseBridgeError) {
                    AppLog.w(TAG, "Couldn't load shared playlists (${error.code})")
                }
            },
        )
        awaitClose { listener.remove() }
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

    override fun merge(id: String, fields: Map<String, Any>, onRejected: (Exception) -> Unit) {
        firestore.setDocument(
            playlist(id),
            fields.withServerUpdateTime(),
            merge = true,
            object : FirestoreWriteCallback {
                override fun onDone() = Unit

                override fun onError(error: FirebaseBridgeError) = onRejected(FirebaseBridgeException(error.code, error.message))
            },
        )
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

    private fun Map<String, Any>.withServerUpdateTime(): Map<String, Any?> =
        this + (RemotePlaylists.UPDATED_AT_FIELD to FirestoreFieldValue.ServerTimestamp)
}
