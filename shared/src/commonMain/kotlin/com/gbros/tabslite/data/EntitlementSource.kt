package com.gbros.tabslite.data

import kotlinx.coroutines.flow.Flow

interface EntitlementSource {
    sealed interface Update {
        /** [fields] has times as epoch milliseconds, and is null if the account has none */
        data class Loaded(val fields: Map<String, Any?>?) : Update

        data object Failed : Update
    }

    /** Kept on the device, so Pro keeps working offline */
    fun observe(uid: String): Flow<Update>
}
