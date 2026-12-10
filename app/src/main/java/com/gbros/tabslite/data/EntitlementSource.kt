package com.gbros.tabslite.data

import kotlinx.coroutines.flow.Flow

/**
 * The Pro entitlements the backend stores (`entitlements/{uid}`), as [AccountRepository] reads
 * them. On Android it's Firestore ([com.gbros.tabslite.platform.FirestoreEntitlementSource]).
 */
interface EntitlementSource {
    sealed interface Update {
        /**
         * The entitlement document's fields (read by [AccountRepository.Entitlement.fromDocument]),
         * with times as epoch milliseconds, or null if the account has none
         */
        data class Loaded(val fields: Map<String, Any?>?) : Update

        /** It couldn't be loaded */
        data object Failed : Update
    }

    /**
     * [uid]'s entitlement, sent again whenever it changes. Kept on the device, so Pro keeps working
     * offline.
     */
    fun observe(uid: String): Flow<Update>
}
