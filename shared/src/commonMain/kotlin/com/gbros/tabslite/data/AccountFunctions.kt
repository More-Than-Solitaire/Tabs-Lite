package com.gbros.tabslite.data

/** The backend functions for linking Pro purchases, deleting the account and signing in on a TV */
interface AccountFunctions {
    /** Thrown when the backend refuses a call; [code] is its error code, such as [ALREADY_EXISTS] */
    class FunctionException(val code: String, message: String?, cause: Throwable? = null) : Exception(message, cause) {
        companion object {
            /** `linkPlayPurchase`/`linkAppStorePurchase`: the purchase is already linked to another account */
            const val ALREADY_EXISTS = "ALREADY_EXISTS"

            /** `linkPlayPurchase`/`linkAppStorePurchase`: the purchase was made from another account. `finishPasskeySignIn`: the passkey doesn't work. */
            const val PERMISSION_DENIED = "PERMISSION_DENIED"

            /** `approveTvSignIn`: no TV is waiting with this code (it's wrong, expired or already used) */
            const val NOT_FOUND = "NOT_FOUND"
            /** `approveTvSignIn`: the code isn't 8 letters */
            const val INVALID_ARGUMENT = "INVALID_ARGUMENT"

            /** `approveTvSignIn`: the code was approved already. Adding a passkey: the user has to sign in again first. */
            const val FAILED_PRECONDITION = "FAILED_PRECONDITION"

            /** `startPasskeyRegistration`: the account has as many passkeys as it can */
            const val RESOURCE_EXHAUSTED = "RESOURCE_EXHAUSTED"
        }
    }

    /**
     * Asks the backend to verify a Play purchase and grant Pro to the signed-in account (`linkPlayPurchase`)
     * @throws FunctionException if the backend refused it
     */
    suspend fun linkPlayPurchase(purchaseToken: String, productId: String)

    /**
     * Asks the backend to verify an App Store purchase ([signedTransaction], as StoreKit signed it) and grant Pro
     * @throws FunctionException if the backend refused it
     */
    suspend fun linkAppStorePurchase(signedTransaction: String) {
        throw UnsupportedOperationException("App Store purchases can't be linked on this platform")
    }

    /**
     * Asks the backend to verify a Play purchase that sponsors Pro for everyone (`linkPlaySponsorship`), to be shown as
     * from [name] once that's approved
     * @throws FunctionException if the backend refused it
     */
    suspend fun linkPlaySponsorship(purchaseToken: String, productId: String, name: String): Unit =
        throw UnsupportedOperationException("Sponsorships aren't sold on this platform")

    /**
     * The sponsorships the signed-in account paid for, newest first (`mySponsorship`)
     * @throws FunctionException if the backend refused it
     */
    suspend fun mySponsorships(): List<OwnSponsorship> = emptyList()

    /**
     * Gives the signed-in account the Pro someone sponsors for everyone (`claimSponsoredPro`), if anyone does
     * @throws FunctionException if the backend refused it
     */
    suspend fun claimSponsoredPro() = Unit

    /**
     * Asks the backend to permanently delete the signed-in account (`deleteAccount`)
     * @throws FunctionException if the backend refused it
     */
    suspend fun deleteAccount()

    /**
     * Starts signing in on this TV with a code (`startTvSignIn`), while nobody is signed in
     * @throws FunctionException if the backend refused it
     */
    suspend fun startTvSignIn(): TvSignInCode = throw UnsupportedOperationException("Only a TV signs in with a code")

    /**
     * Asks whether the code shown on this TV has been approved (`pollTvSignIn`)
     * @throws FunctionException if the backend refused it
     */
    suspend fun pollTvSignIn(secret: String): TvSignInPoll = throw UnsupportedOperationException("Only a TV signs in with a code")

    /**
     * Signs the TV that shows [userCode] in to the signed-in account (`approveTvSignIn`)
     * @throws FunctionException if the backend refused it
     */
    suspend fun approveTvSignIn(userCode: String): Unit = throw UnsupportedOperationException("TVs are approved on the website on this platform")

    /**
     * The options to sign in with a passkey (`startPasskeySignIn`), for [Passkeys.get]
     * @throws FunctionException if the backend refused it
     */
    suspend fun startPasskeySignIn(): String = throw UnsupportedOperationException("No passkeys")

    /**
     * The custom token for the account of the passkey that gave [answer] (`finishPasskeySignIn`)
     * @throws FunctionException if the backend refused it, with [FunctionException.PERMISSION_DENIED] for a passkey that no longer works
     */
    suspend fun finishPasskeySignIn(answer: String): String = throw UnsupportedOperationException("No passkeys")

    /**
     * The options to add a passkey to the signed-in account (`startPasskeyRegistration`), for [Passkeys.create]
     * @throws FunctionException if the backend refused it, with [FunctionException.FAILED_PRECONDITION] if the user has to sign in again first
     */
    suspend fun startPasskeyRegistration(): String = throw UnsupportedOperationException("No passkeys")

    /**
     * Adds the passkey that gave [answer] to the signed-in account, called [name] (`finishPasskeyRegistration`)
     * @throws FunctionException if the backend refused it, as [startPasskeyRegistration]
     */
    suspend fun finishPasskeyRegistration(answer: String, name: String): Passkey = throw UnsupportedOperationException("No passkeys")

    /**
     * The signed-in account's passkeys, oldest first (`listPasskeys`)
     * @throws FunctionException if the backend refused it
     */
    suspend fun listPasskeys(): List<Passkey> = emptyList()

    /**
     * Stops the passkey [id] from signing in to the signed-in account (`deletePasskey`)
     * @throws FunctionException if the backend refused it
     */
    suspend fun deletePasskey(id: String): Unit = throw UnsupportedOperationException("No passkeys")

    /**
     * Sends the signed-in account's push messages to the device with this Firebase installation ID (`registerPushDevice`), and no other account's
     * @throws FunctionException if the backend refused it
     */
    suspend fun registerPushDevice(installationId: String): Unit = throw UnsupportedOperationException("No push notifications")

    /**
     * Stops sending the signed-in account's push messages to the device (`unregisterPushDevice`), if it does
     * @throws FunctionException if the backend refused it
     */
    suspend fun unregisterPushDevice(installationId: String): Unit = throw UnsupportedOperationException("No push notifications")

    /**
     * Turns emails about the moderators' answers on or off for the signed-in account (`setReviewEmails`)
     * @throws FunctionException if the backend refused it
     */
    suspend fun setReviewEmails(enabled: Boolean): Unit = throw UnsupportedOperationException("No review emails")
}

/** [secret] is never shown, put in a link or logged. */
data class TvSignInCode(val secret: String, val userCode: String, val expiresInSeconds: Long, val pollIntervalSeconds: Long) {
    override fun toString() = "TvSignInCode(expiresInSeconds=$expiresInSeconds)"  // without the code and the secret
}

/** Whether a TV's code has been approved, from [AccountFunctions.pollTvSignIn] */
sealed interface TvSignInPoll {
    /** Not approved yet */
    data object Pending : TvSignInPoll

    /** The code ran out or was used; the TV needs another */
    data object Expired : TvSignInPoll

    /** [token] signs the TV in; the backend gives it out only once */
    class Approved(val token: String) : TvSignInPoll
}
