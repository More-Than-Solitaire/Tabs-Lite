package com.gbros.tabslite.data

/**
 * The system's Google account picker, which gives an ID token for
 * [AccountAuth.signInWithGoogleIdToken]. On Android it's Credential Manager
 * ([com.gbros.tabslite.platform.CredentialManagerGoogleSignIn]).
 */
interface GoogleSignIn {
    /**
     * How picking an account ended
     */
    sealed interface Result {
        data class Token(val idToken: String) : Result

        /** The user closed the picker */
        data object Cancelled : Result

        /** There's no Google account on the device to pick */
        data object NoAccount : Result

        /** The picker returned a credential that isn't a Google ID token */
        data class UnexpectedCredential(val type: String) : Result
    }

    /**
     * Whether Google sign-in is set up in this build
     */
    val isAvailable: Boolean

    /**
     * Show the account picker over [host]
     *
     * @throws Exception if it failed for another reason (for example no internet)
     */
    suspend fun requestIdToken(host: UiHost): Result

    /**
     * Forget the account that was picked, so the picker asks again next time
     */
    suspend fun clearCredentials()
}
