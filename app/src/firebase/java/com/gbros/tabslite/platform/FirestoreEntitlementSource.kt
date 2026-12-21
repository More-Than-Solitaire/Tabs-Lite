package com.gbros.tabslite.platform

import com.gbros.tabslite.data.EntitlementSource
import com.gbros.tabslite.utilities.AppLog
import com.gbros.tabslite.utilities.TAG
import com.google.firebase.Firebase
import com.google.firebase.firestore.firestore
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow

/**
 * [EntitlementSource] on Cloud Firestore
 */
class FirestoreEntitlementSource : EntitlementSource {
    override fun observe(uid: String): Flow<EntitlementSource.Update> = callbackFlow {
        // Firestore caches this document, so Pro keeps working offline
        val registration = Firebase.firestore.collection("entitlements").document(uid)
            .addSnapshotListener { snapshot, error ->
                if (error != null) {
                    AppLog.w(TAG, "Couldn't load the Pro entitlement", error)
                    trySend(EntitlementSource.Update.Failed)
                } else {
                    val fields = if (snapshot != null && snapshot.exists()) snapshot.data.orEmpty().toPlain() else null
                    trySend(EntitlementSource.Update.Loaded(fields))
                }
            }
        awaitClose { registration.remove() }
    }
}
