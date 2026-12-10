package com.gbros.tabslite.testing

import com.gbros.tabslite.data.GoogleSignIn
import com.gbros.tabslite.data.UiHost

/**
 * The device's Google accounts, as the system's account picker offers them
 */
class FakeGoogleSignIn : GoogleSignIn {

    /**
     * The Google account the user picks, or null if the device has none
     */
    var account: String? = "player@example.com"

    /**
     * Whether the user closes the picker instead of picking an account
     */
    var userCancels = false

    override val isAvailable: Boolean = true

    override suspend fun requestIdToken(host: UiHost): GoogleSignIn.Result = when {
        userCancels -> GoogleSignIn.Result.Cancelled
        account == null -> GoogleSignIn.Result.NoAccount
        else -> GoogleSignIn.Result.Token(TOKEN_PREFIX + account)
    }

    override suspend fun clearCredentials() {}

    companion object {
        /**
         * ID tokens are this followed by the account's address, which [FakeAccountServer] reads back
         */
        const val TOKEN_PREFIX = "google-id-token:"
    }
}

/**
 * The screen tests show system UI over
 */
object TestUiHost : UiHost
