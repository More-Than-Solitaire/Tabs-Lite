package com.gbros.tabslite.data

/** The system's Google account picker, which gives an ID token for [AccountAuth.signInWithGoogleIdToken] */
interface GoogleSignIn {
    /** How picking an account ended */
    sealed interface Result {
        /** The picked account's Google ID token */
        data class Token(val idToken: String) : Result
        /** The user closed the picker */
        data object Cancelled : Result
        /** There's no Google account on the device to pick */
        data object NoAccount : Result
        /** The picker returned a credential that isn't a Google ID token; [type] is its type */
        data class UnexpectedCredential(val type: String) : Result
    }

    /** Whether Google sign-in can be used in this build */
    val isAvailable: Boolean

    /** @throws Exception if it failed for another reason (for example no internet) */
    suspend fun requestIdToken(host: UiHost): Result

    /** So the picker asks again next time */
    suspend fun clearCredentials()
}
