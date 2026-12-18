package com.gbros.tabslite.data

import kotlinx.coroutines.flow.StateFlow

/** [displayName] is only suggested as the name to show when joining something shared; it's never logged. */
data class AccountUser(val uid: String, val email: String?, val displayName: String? = null)

/** Failures are thrown as exceptions whose messages can be shown to the user. */
interface AccountAuth {
    /** Updated on every sign-in and sign-out, including a session restored at startup */
    val currentUser: StateFlow<AccountUser?>

    /** Signs in with an ID token from [GoogleSignIn] */
    suspend fun signInWithGoogleIdToken(idToken: String)

    /**
     * [rawNonce] is the nonce whose SHA-256 the Apple request carried. Platforms without Sign in
     * with Apple (Android) don't offer it, so they keep this default.
     */
    suspend fun signInWithAppleIdToken(idToken: String, rawNonce: String) {
        throw UnsupportedOperationException("Sign in with Apple isn't available on this platform")
    }

    /** [continueUrl] is where the link goes when it's opened somewhere the app doesn't handle it */
    suspend fun sendSignInLinkToEmail(email: String, continueUrl: String)

    /** How a TV signs in once the code it shows is approved on another device */
    suspend fun signInWithCustomToken(token: String) {
        throw UnsupportedOperationException("Custom tokens aren't used on this platform")
    }

    /** Whether [link] is an email sign-in link */
    fun isSignInWithEmailLink(link: String): Boolean

    /**
     * [email] must be the address it was sent to. Throws [LinkUnusableException] if the link has
     * expired or was already used, so no address would do.
     */
    suspend fun signInWithEmailLink(email: String, link: String)

    /** Signs out of the account on this device */
    fun signOut()

    /** An email sign-in link that has expired, was already used, or is broken */
    class LinkUnusableException(message: String?, cause: Throwable? = null) : Exception(message, cause)
}
