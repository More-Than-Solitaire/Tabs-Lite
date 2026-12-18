package com.gbros.tabslite.data

interface AccountFunctions {
    class FunctionException(val code: String, message: String?, cause: Throwable? = null) : Exception(message, cause) {
        companion object {
            /** `linkPlayPurchase`/`linkAppStorePurchase`: the purchase is already linked to another account */
            const val ALREADY_EXISTS = "ALREADY_EXISTS"

            /** `linkPlayPurchase`/`linkAppStorePurchase`: the purchase was made from another account */
            const val PERMISSION_DENIED = "PERMISSION_DENIED"

            /** `approveTvSignIn`: no TV is waiting with this code (it's wrong, expired or already used) */
            const val NOT_FOUND = "NOT_FOUND"
            const val INVALID_ARGUMENT = "INVALID_ARGUMENT"

            /** `approveTvSignIn`: the code was approved already */
            const val FAILED_PRECONDITION = "FAILED_PRECONDITION"
        }
    }

    /** @throws FunctionException if the backend refused it */
    suspend fun linkPlayPurchase(purchaseToken: String, productId: String)

    /**
     * [signedTransaction] is the purchase's transaction as StoreKit signed it (JWS).
     * @throws FunctionException if the backend refused it
     */
    suspend fun linkAppStorePurchase(signedTransaction: String) {
        throw UnsupportedOperationException("App Store purchases can't be linked on this platform")
    }

    /** @throws FunctionException if the backend refused it */
    suspend fun deleteAccount()

    /** @throws FunctionException if the backend refused it */
    suspend fun startTvSignIn(): TvSignInCode = throw UnsupportedOperationException("Only a TV signs in with a code")

    /** @throws FunctionException if the backend refused it */
    suspend fun pollTvSignIn(secret: String): TvSignInPoll = throw UnsupportedOperationException("Only a TV signs in with a code")

    /** @throws FunctionException if the backend refused it */
    suspend fun approveTvSignIn(userCode: String): Unit = throw UnsupportedOperationException("TVs are approved on the website on this platform")
}

/** [secret] is never shown, put in a link or logged. */
data class TvSignInCode(val secret: String, val userCode: String, val expiresInSeconds: Long, val pollIntervalSeconds: Long) {
    override fun toString() = "TvSignInCode(expiresInSeconds=$expiresInSeconds)"  // without the code and the secret
}

sealed interface TvSignInPoll {
    data object Pending : TvSignInPoll

    /** The code ran out or was used; the TV needs another */
    data object Expired : TvSignInPoll

    /** [token] signs the TV in; the backend gives it out only once */
    class Approved(val token: String) : TvSignInPoll
}
