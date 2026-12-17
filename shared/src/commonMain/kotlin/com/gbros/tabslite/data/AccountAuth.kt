package com.gbros.tabslite.data

import kotlinx.coroutines.flow.StateFlow

/**
 * A signed in Tabs Lite account
 *
 * @property email The account's email address, if it has one
 * @property displayName The account's name (from Google sign-in), if it has one. It's only
 * suggested as the name to show when joining something shared; it's never logged.
 */
data class AccountUser(val uid: String, val email: String?, val displayName: String? = null)

/**
 * Signing in to a Tabs Lite account, as [AccountRepository] needs it. On Android it's Firebase Auth
 * ([com.gbros.tabslite.platform.FirebaseAccountAuth]). Failures are thrown as exceptions whose
 * messages can be shown to the user.
 */
interface AccountAuth {
    /**
     * The signed in user, or null if nobody is signed in. Updated on every sign-in and sign-out,
     * including a session restored at startup.
     */
    val currentUser: StateFlow<AccountUser?>

    /**
     * Sign in with an ID token from Google sign-in ([GoogleSignIn])
     */
    suspend fun signInWithGoogleIdToken(idToken: String)

    /**
     * Sign in with an ID token from Sign in with Apple, which the App Store requires of iOS apps that
     * offer Google sign-in. [rawNonce] is the nonce whose SHA-256 the Apple request carried. Platforms
     * without Sign in with Apple (Android) don't offer it, so they keep this default.
     */
    suspend fun signInWithAppleIdToken(idToken: String, rawNonce: String) {
        throw UnsupportedOperationException("Sign in with Apple isn't available on this platform")
    }

    /**
     * Email [email] a link that signs in to its account when opened in the app
     *
     * @param continueUrl Where the link goes when it's opened somewhere the app doesn't handle it
     */
    suspend fun sendSignInLinkToEmail(email: String, continueUrl: String)

    /**
     * Sign in with a custom token from the backend, which is how a TV signs in once the code it shows
     * is approved on another device (see [AccountFunctions.pollTvSignIn])
     */
    suspend fun signInWithCustomToken(token: String) {
        throw UnsupportedOperationException("Custom tokens aren't used on this platform")
    }

    /**
     * Whether [link] is a sign-in link from [sendSignInLinkToEmail]
     */
    fun isSignInWithEmailLink(link: String): Boolean

    /**
     * Sign in with a link from [sendSignInLinkToEmail]; [email] must be the address it was sent to
     *
     * @throws LinkUnusableException if the link has expired or was already used, so no address would do
     */
    suspend fun signInWithEmailLink(email: String, link: String)

    fun signOut()

    /** An email sign-in link that has expired, was already used, or is broken */
    class LinkUnusableException(message: String?, cause: Throwable? = null) : Exception(message, cause)
}
