package com.gbros.tabslite.platform

import com.gbros.tabslite.data.ChordFollowRecordingStore
import com.gbros.tabslite.utilities.AccessDeniedException
import com.gbros.tabslite.utilities.TabsBackend
import com.google.firebase.storage.FirebaseStorage
import com.google.firebase.storage.StorageException
import com.google.firebase.storage.StorageMetadata
import kotlinx.coroutines.tasks.await

/** Uploads chord following recordings to Cloud Storage's default bucket, under `chordFollowRecordings/` */
class FirebaseStorageRecordingStore : ChordFollowRecordingStore {
    override suspend fun upload(name: String, file: ByteArray) {
        // storage.rules only accepts this content type
        val metadata = StorageMetadata.Builder().setContentType("application/octet-stream").build()
        try {
            FirebaseStorage.getInstance().reference.child("$FOLDER/$name").putBytes(file, metadata).await()
        } catch (ex: StorageException) {
            throw when (ex.errorCode) {
                StorageException.ERROR_NOT_AUTHENTICATED, StorageException.ERROR_NOT_AUTHORIZED ->
                    AccessDeniedException("Cloud Storage refused the recording (${ex.errorCode})", ex)
                StorageException.ERROR_RETRY_LIMIT_EXCEEDED -> TabsBackend.NoInternetException("Cloud Storage couldn't be reached", ex)
                else -> ex
            }
        }
    }

    companion object {
        /** The folder recordings go in, as storage.rules names it */
        const val FOLDER = "chordFollowRecordings"
    }
}
