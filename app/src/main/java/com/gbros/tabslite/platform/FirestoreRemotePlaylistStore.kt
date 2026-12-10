package com.gbros.tabslite.platform

import android.util.Log
import com.gbros.tabslite.data.sync.RemotePlaylistStore
import com.gbros.tabslite.data.sync.RemotePlaylists
import com.gbros.tabslite.utilities.TAG
import com.google.firebase.Firebase
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.FirebaseFirestoreException
import com.google.firebase.firestore.MetadataChanges
import com.google.firebase.firestore.SetOptions
import com.google.firebase.firestore.Source
import com.google.firebase.firestore.firestore
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.tasks.await

/**
 * [RemotePlaylistStore] on Cloud Firestore. Firestore is only touched once a method is called.
 */
class FirestoreRemotePlaylistStore : RemotePlaylistStore {
    private val firestore get() = Firebase.firestore
    private val collection get() = firestore.collection(RemotePlaylists.COLLECTION)

    override fun observeOwned(uid: String): Flow<RemotePlaylistStore.Snapshot> = callbackFlow {
        val query = collection.whereEqualTo(RemotePlaylists.OWNER_FIELD, uid)
        // include metadata changes so the switch from cached to server data is seen even when the
        // documents themselves didn't change
        val registration = query.addSnapshotListener(MetadataChanges.INCLUDE) { snapshot, error ->
            if (error != null) {
                Log.w(TAG, "Couldn't load synced playlists", error)
            } else if (snapshot != null) {
                val documents = snapshot.documents.map { document -> RemotePlaylistStore.Document(document.id, document.data.orEmpty().toPlain()) }
                trySend(RemotePlaylistStore.Snapshot(documents, snapshot.metadata.isFromCache))
            }
        }
        awaitClose { registration.remove() }
    }

    override fun observeShared(uid: String): Flow<Set<String>> = callbackFlow {
        val query = collection
            .whereEqualTo(RemotePlaylists.OWNER_FIELD, uid)
            .whereEqualTo(RemotePlaylists.VISIBILITY_FIELD, RemotePlaylists.LINK)
        val registration = query.addSnapshotListener { snapshot, error ->
            if (error != null) {
                Log.w(TAG, "Couldn't load shared playlists", error)
            } else if (snapshot != null) {
                trySend(snapshot.documents.map { document -> document.id }.toSet())
            }
        }
        awaitClose { registration.remove() }
    }

    override suspend fun getOrCreateFavoritesId(uid: String, newId: () -> String): String {
        val user = firestore.collection(RemotePlaylists.USERS_COLLECTION).document(uid)
        return firestore.runTransaction { transaction ->
            transaction.get(user).getString(RemotePlaylists.FAVORITES_ID_FIELD)
                ?: newId().also { id ->
                    transaction.set(user, mapOf(RemotePlaylists.FAVORITES_ID_FIELD to id), SetOptions.merge())
                }
        }.await()
    }

    override fun merge(id: String, fields: Map<String, Any>, onRejected: (Exception) -> Unit) {
        collection.document(id).set(fields.withServerUpdateTime(), SetOptions.merge()).addOnFailureListener(onRejected)
    }

    override suspend fun mergeAndWait(id: String, fields: Map<String, Any>) {
        collection.document(id).set(fields.withServerUpdateTime(), SetOptions.merge()).await()
    }

    override suspend fun update(id: String, field: String, value: Any) {
        collection.document(id).update(field, value).await()
    }

    override suspend fun existsOnServer(id: String): Boolean = collection.document(id).get(Source.SERVER).await().exists()

    override suspend fun read(id: String): Map<String, Any?>? {
        val document = try {
            collection.document(id).get(Source.SERVER).await()
        } catch (ex: FirebaseFirestoreException) {
            // the rules only let others read a playlist while it's shared
            if (ex.code == FirebaseFirestoreException.Code.PERMISSION_DENIED) return null
            throw ex
        }
        return document.data?.toPlain()
    }

    private fun Map<String, Any>.withServerUpdateTime(): Map<String, Any> =
        this + (RemotePlaylists.UPDATED_AT_FIELD to FieldValue.serverTimestamp())
}
