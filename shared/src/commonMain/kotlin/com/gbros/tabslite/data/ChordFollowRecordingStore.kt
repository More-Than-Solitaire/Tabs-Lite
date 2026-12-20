package com.gbros.tabslite.data

/** Where chord following recordings are uploaded (Cloud Storage for Firebase in the full edition) */
interface ChordFollowRecordingStore {
    /**
     * Uploads [file] as a new recording named [name]; throws [com.gbros.tabslite.utilities.AccessDeniedException] if
     * it's refused (the user signed out), so it's not worth sending again
     */
    suspend fun upload(name: String, file: ByteArray)

    /** Nowhere to upload: recordings are dropped */
    object None : ChordFollowRecordingStore {
        override suspend fun upload(name: String, file: ByteArray) = Unit
    }
}
