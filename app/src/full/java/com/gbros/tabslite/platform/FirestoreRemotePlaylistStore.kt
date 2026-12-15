package com.gbros.tabslite.platform

import com.gbros.tabslite.data.sync.RemotePlaylistStore
import com.gbros.tabslite.data.sync.RemotePlaylists
import com.gbros.tabslite.data.sync.SharingRules
import com.gbros.tabslite.utilities.ErrorReports
import com.gbros.tabslite.utilities.TAG
import com.google.firebase.Firebase
import com.google.firebase.Timestamp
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
import java.util.Date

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
                // fail the flow, so whoever collects it (the syncer) retries
                ErrorReports.unexpected(TAG, "Couldn't load synced playlists", error, what = "playlist.listen")
                close(error)
            } else if (snapshot != null) {
                val documents = snapshot.documents.map { document -> RemotePlaylistStore.Document(document.id, document.data.orEmpty().toPlain()) }
                trySend(RemotePlaylistStore.Snapshot(documents, snapshot.metadata.isFromCache))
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

    //#region sharing with people

    private fun invites(id: String) = collection.document(id).collection(SharingRules.INVITES_COLLECTION)

    private fun access(id: String) = collection.document(id).collection(SharingRules.ACCESS_COLLECTION)

    override suspend fun readInvite(id: String, secret: String): SharingRules.Invite? = firestoreCall {
        SharingRules.parseInvite(invites(id).document(secret).get(Source.SERVER).await().data?.toPlain())
    }

    override suspend fun createInvite(id: String, secret: String, invite: SharingRules.Invite) = firestoreCall {
        invites(id).document(secret).set(mapOf("by" to invite.by, "expiresAt" to Timestamp(Date(invite.expiresAtMs)))).await()
        Unit
    }

    override suspend fun join(id: String, uid: String, access: Map<String, Any>) = firestoreCall {
        firestore.batch()
            .set(access(id).document(uid), access + ("joinedAt" to FieldValue.serverTimestamp()))
            .update(collection.document(id), SharingRules.MEMBERS_FIELD, FieldValue.arrayUnion(uid))
            .commit().await()
        Unit
    }

    override suspend fun removeMember(id: String, uid: String) = firestoreCall {
        firestore.batch()
            .update(collection.document(id), SharingRules.MEMBERS_FIELD, FieldValue.arrayRemove(uid))
            .delete(access(id).document(uid))
            .commit().await()
        Unit
    }

    override suspend fun readAccess(id: String): List<SharingRules.Access> = firestoreCall {
        access(id).get(Source.SERVER).await().documents.map { document -> SharingRules.parseAccess(document.id, document.data.orEmpty().toPlain()) }
    }

    override suspend fun readAccess(id: String, uid: String): SharingRules.Access? = firestoreCall {
        access(id).document(uid).get(Source.SERVER).await().data?.let { SharingRules.parseAccess(uid, it.toPlain()) }
    }

    //#endregion

    private fun Map<String, Any>.withServerUpdateTime(): Map<String, Any> =
        this + (RemotePlaylists.UPDATED_AT_FIELD to FieldValue.serverTimestamp())
}
