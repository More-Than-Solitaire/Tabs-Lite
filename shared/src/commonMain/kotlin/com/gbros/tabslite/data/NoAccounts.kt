package com.gbros.tabslite.data

import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.flowOf

// Stand-ins for the account services in an edition without accounts (Edition.FOSS): nobody is
// ever signed in, so nothing is ever Pro. Calls that only make sense for a signed in account throw
// AccountsUnavailableException; the screens hide whatever would make them.

/**
 * Sign-in that's never available: nobody is ever signed in
 */
object NoAccountAuth : AccountAuth {
    override val currentUser: StateFlow<AccountUser?> = MutableStateFlow<AccountUser?>(null).asStateFlow()

    override suspend fun signInWithGoogleIdToken(idToken: String): Unit = throw AccountsUnavailableException()

    override suspend fun signInWithAppleIdToken(idToken: String, rawNonce: String): Unit = throw AccountsUnavailableException()

    override suspend fun sendSignInLinkToEmail(email: String, continueUrl: String): Unit = throw AccountsUnavailableException()

    override fun isSignInWithEmailLink(link: String): Boolean = false

    override suspend fun signInWithEmailLink(email: String, link: String): Unit = throw AccountsUnavailableException()

    override fun signOut() {}
}

/**
 * No Google sign-in
 */
object NoGoogleSignIn : GoogleSignIn {
    override val isAvailable: Boolean = false

    override suspend fun requestIdToken(host: UiHost): GoogleSignIn.Result = throw AccountsUnavailableException()

    override suspend fun clearCredentials() {}
}

/**
 * No entitlements: no account is ever Pro
 */
object NoEntitlements : EntitlementSource {
    override fun observe(uid: String): Flow<EntitlementSource.Update> = flowOf(EntitlementSource.Update.Loaded(null))
}

/**
 * No account functions to call
 */
object NoAccountFunctions : AccountFunctions {
    override suspend fun linkPlayPurchase(purchaseToken: String, productId: String): Unit = throw AccountsUnavailableException()

    override suspend fun linkAppStorePurchase(signedTransaction: String): Unit = throw AccountsUnavailableException()

    override suspend fun deleteAccount(): Unit = throw AccountsUnavailableException()
}

/**
 * No store to buy Pro from: there's no product, and never a purchase
 */
object NoProPurchases : ProPurchases {
    override val product: StateFlow<ProPurchases.Product?> = MutableStateFlow<ProPurchases.Product?>(null).asStateFlow()

    override val purchase: StateFlow<ProPurchases.Purchase?> = MutableStateFlow<ProPurchases.Purchase?>(null).asStateFlow()

    override val purchaseFailed: StateFlow<Boolean> = MutableStateFlow(false).asStateFlow()

    override fun start() {}

    override fun launchPurchase(host: UiHost, obfuscatedAccountId: String): Boolean = false
}
