package com.gbros.tabslite.data

interface GoogleSignIn {
    sealed interface Result {
        data class Token(val idToken: String) : Result
        data object Cancelled : Result
        data object NoAccount : Result
        data class UnexpectedCredential(val type: String) : Result
    }

    val isAvailable: Boolean

    /** @throws Exception if it failed for another reason (for example no internet) */
    suspend fun requestIdToken(host: UiHost): Result

    /** So the picker asks again next time */
    suspend fun clearCredentials()
}
