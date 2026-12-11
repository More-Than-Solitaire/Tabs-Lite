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
}
