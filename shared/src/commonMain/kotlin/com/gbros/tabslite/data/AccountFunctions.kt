package com.gbros.tabslite.data

/**
 * The backend functions the signed in account calls. On Android they're Firebase callable
 * functions ([com.gbros.tabslite.platform.FirebaseAccountFunctions]).
 */
interface AccountFunctions {
    /**
     * Thrown when the backend refuses a call
     *
     * @property code The backend's error code, such as [ALREADY_EXISTS]
     */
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

    /**
     * Ask the backend to verify a Play purchase and grant Pro to the signed in account
     * (`linkPlayPurchase`)
     *
     * @throws FunctionException if the backend refused it
     */
    suspend fun linkPlayPurchase(purchaseToken: String, productId: String)

    /**
     * Ask the backend to verify an App Store purchase and grant Pro to the signed in account
     * (`linkAppStorePurchase`, see ios/INTEGRATION.md). Only the iOS app calls it.
     *
     * @param signedTransaction The purchase's transaction as StoreKit signed it (JWS)
     * @throws FunctionException if the backend refused it
     */
    suspend fun linkAppStorePurchase(signedTransaction: String) {
        throw UnsupportedOperationException("App Store purchases can't be linked on this platform")
    }

    /**
     * Permanently delete the signed in account and everything stored for it (`deleteAccount`)
     *
     * @throws FunctionException if the backend refused it
     */
    suspend fun deleteAccount()

    /**
     * Start signing in on this TV (`startTvSignIn`): nobody is signed in yet
     *
     * @throws FunctionException if the backend refused it
     */
    suspend fun startTvSignIn(): TvSignInCode = throw UnsupportedOperationException("Only a TV signs in with a code")

    /**
     * Ask whether the code shown on this TV has been approved (`pollTvSignIn`)
     *
     * @param secret The [TvSignInCode.secret]
     * @throws FunctionException if the backend refused it
     */
    suspend fun pollTvSignIn(secret: String): TvSignInPoll = throw UnsupportedOperationException("Only a TV signs in with a code")

    /**
     * Sign the TV that shows [userCode] in to the signed in account (`approveTvSignIn`)
     *
     * @throws FunctionException if the backend refused it
     */
    suspend fun approveTvSignIn(userCode: String): Unit = throw UnsupportedOperationException("TVs are approved on the website on this platform")
}

/**
 * A TV's pending sign-in
 *
 * @property secret Proves to the backend that it's this TV asking. Never shown, put in a link or logged.
 * @property userCode The 8 letters the user enters or scans on another device
 */
data class TvSignInCode(val secret: String, val userCode: String, val expiresInSeconds: Long, val pollIntervalSeconds: Long) {
    override fun toString() = "TvSignInCode(expiresInSeconds=$expiresInSeconds)"  // without the code and the secret
}

/** Whether a TV's code has been approved */
sealed interface TvSignInPoll {
    data object Pending : TvSignInPoll

    /** The code ran out or was used; the TV needs another */
    data object Expired : TvSignInPoll

    /** [token] signs the TV in; the backend gives it out only once */
    class Approved(val token: String) : TvSignInPoll
}
