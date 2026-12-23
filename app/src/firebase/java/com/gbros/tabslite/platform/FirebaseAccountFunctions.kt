package com.gbros.tabslite.platform

import com.gbros.tabslite.data.AccountFunctions
import com.gbros.tabslite.data.OwnSponsorship
import com.gbros.tabslite.data.TvSignInCode
import com.gbros.tabslite.data.TvSignInPoll
import com.google.firebase.functions.HttpsCallableResult
import com.google.firebase.Firebase
import com.google.firebase.functions.FirebaseFunctionsException
import com.google.firebase.functions.functions
import kotlinx.coroutines.tasks.await

/**
 * [AccountFunctions] as Firebase callable functions
 */
class FirebaseAccountFunctions : AccountFunctions {
    override suspend fun linkPlayPurchase(purchaseToken: String, productId: String) {
        call {
            Firebase.functions.getHttpsCallable("linkPlayPurchase")
                .call(mapOf("purchaseToken" to purchaseToken, "productId" to productId))
                .await()
        }
    }

    override suspend fun linkPlaySponsorship(purchaseToken: String, productId: String, name: String) {
        call {
            Firebase.functions.getHttpsCallable("linkPlaySponsorship")
                .call(mapOf("purchaseToken" to purchaseToken, "productId" to productId, "name" to name))
                .await()
        }
    }

    override suspend fun mySponsorships(): List<OwnSponsorship> {
        val data = call { Firebase.functions.getHttpsCallable("mySponsorship").call().await().fields() }
        return (data["sponsorships"] as List<*>).map { OwnSponsorship.fromMap(it as Map<*, *>) }
    }

    override suspend fun claimSponsoredPro() {
        call { Firebase.functions.getHttpsCallable("claimSponsoredPro").call().await() }
    }

    override suspend fun deleteAccount() {
        call { Firebase.functions.getHttpsCallable("deleteAccount").call().await() }
    }

    override suspend fun startTvSignIn(): TvSignInCode {
        val data = call { Firebase.functions.getHttpsCallable("startTvSignIn").call().await().fields() }
        return TvSignInCode(
            secret = data["secret"] as String,
            userCode = data["userCode"] as String,
            expiresInSeconds = (data["expiresInSeconds"] as Number).toLong(),
            pollIntervalSeconds = (data["pollIntervalSeconds"] as Number).toLong(),
        )
    }

    override suspend fun pollTvSignIn(secret: String): TvSignInPoll {
        val data = call { Firebase.functions.getHttpsCallable("pollTvSignIn").call(mapOf("secret" to secret)).await().fields() }
        return when (data["status"]) {
            "approved" -> TvSignInPoll.Approved(data["token"] as String)
            "expired" -> TvSignInPoll.Expired
            else -> TvSignInPoll.Pending
        }
    }

    override suspend fun approveTvSignIn(userCode: String) {
        call { Firebase.functions.getHttpsCallable("approveTvSignIn").call(mapOf("userCode" to userCode)).await() }
    }

    /** The function's result, as the map of fields it returns */
    private fun HttpsCallableResult.fields(): Map<*, *> = data as Map<*, *>

    /**
     * Run [block], turning the backend's refusals into [AccountFunctions.FunctionException]s with
     * the same message, and the original as their cause
     */
    private suspend fun <T> call(block: suspend () -> T): T = try {
        block()
    } catch (ex: FirebaseFunctionsException) {
        throw AccountFunctions.FunctionException(ex.code.name, ex.localizedMessage, ex)
    }
}
