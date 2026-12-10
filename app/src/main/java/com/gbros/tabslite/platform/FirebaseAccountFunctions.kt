package com.gbros.tabslite.platform

import com.gbros.tabslite.data.AccountFunctions
import com.google.firebase.Firebase
import com.google.firebase.functions.FirebaseFunctionsException
import com.google.firebase.functions.functions
import kotlinx.coroutines.tasks.await

/**
 * [AccountFunctions] as Firebase callable functions
 */
class FirebaseAccountFunctions : AccountFunctions {
    override suspend fun linkPlayPurchase(purchaseToken: String, productId: String) = call {
        Firebase.functions.getHttpsCallable("linkPlayPurchase")
            .call(mapOf("purchaseToken" to purchaseToken, "productId" to productId))
            .await()
    }

    override suspend fun deleteAccount() = call {
        Firebase.functions.getHttpsCallable("deleteAccount").call().await()
    }

    /**
     * Run [block], turning the backend's refusals into [AccountFunctions.FunctionException]s with
     * the same message, and the original as their cause
     */
    private suspend fun call(block: suspend () -> Any?) {
        try {
            block()
        } catch (ex: FirebaseFunctionsException) {
            throw AccountFunctions.FunctionException(ex.code.name, ex.localizedMessage, ex)
        }
    }
}
