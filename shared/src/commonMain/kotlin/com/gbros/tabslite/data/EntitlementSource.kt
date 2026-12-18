package com.gbros.tabslite.data

import kotlinx.coroutines.flow.Flow

/** The Pro entitlements the backend stores (`entitlements/{uid}`), as [AccountRepository] reads them */
interface EntitlementSource {
    /** One update of an account's entitlement */
    sealed interface Update {
        /** [fields] has times as epoch milliseconds, and is null if the account has none */
        data class Loaded(val fields: Map<String, Any?>?) : Update

        /** It couldn't be loaded */
        data object Failed : Update
    }

    /** Kept on the device, so Pro keeps working offline */
    fun observe(uid: String): Flow<Update>
}
