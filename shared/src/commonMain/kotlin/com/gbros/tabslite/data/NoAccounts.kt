package com.gbros.tabslite.data

import com.gbros.tabslite.data.sync.SharingRules
import com.gbros.tabslite.utilities.TabSharingBackend
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.flowOf

// Calls that only make sense for a signed in account throw AccountsUnavailableException; the
// screens hide whatever would make them.

/** Sign-in for an edition without accounts: nobody is ever signed in */
object NoAccountAuth : AccountAuth {
    override val currentUser: StateFlow<AccountUser?> = MutableStateFlow<AccountUser?>(null).asStateFlow()

    override suspend fun signInWithGoogleIdToken(idToken: String): Unit = throw AccountsUnavailableException()

    override suspend fun signInWithAppleIdToken(idToken: String, rawNonce: String): Unit = throw AccountsUnavailableException()

    override suspend fun sendSignInLinkToEmail(email: String, continueUrl: String): Unit = throw AccountsUnavailableException()

    override fun isSignInWithEmailLink(link: String): Boolean = false

    override suspend fun signInWithEmailLink(email: String, link: String): Unit = throw AccountsUnavailableException()

    override fun signOut() {}
}

/** No Google sign-in: [isAvailable] is false */
object NoGoogleSignIn : GoogleSignIn {
    override val isAvailable: Boolean = false

    override suspend fun requestIdToken(host: UiHost): GoogleSignIn.Result = throw AccountsUnavailableException()

    override suspend fun clearCredentials() {}
}

/** No entitlements: every account loads as having none, so nobody is Pro */
object NoEntitlements : EntitlementSource {
    override fun observe(uid: String): Flow<EntitlementSource.Update> = flowOf(EntitlementSource.Update.Loaded(null))
}

/** No account functions: linking purchases and deleting the account throw [AccountsUnavailableException] */
object NoAccountFunctions : AccountFunctions {
    override suspend fun linkPlayPurchase(purchaseToken: String, productId: String): Unit = throw AccountsUnavailableException()

    override suspend fun linkAppStorePurchase(signedTransaction: String): Unit = throw AccountsUnavailableException()

    override suspend fun deleteAccount(): Unit = throw AccountsUnavailableException()
}

/** No sharing of tabs with specific people: every call throws [AccountsUnavailableException] */
object NoTabSharing : TabSharingBackend {
    override suspend fun createTabInvite(tabId: String, secret: String, invite: SharingRules.Invite): Unit = throw AccountsUnavailableException()

    override suspend fun fetchTabInvite(tabId: String, secret: String): SharingRules.Invite? = throw AccountsUnavailableException()

    override suspend fun hasLiveTabInvites(tabId: String, nowMs: Long): Boolean = throw AccountsUnavailableException()

    override suspend fun cancelTabInvites(tabId: String, nowMs: Long): Unit = throw AccountsUnavailableException()

    override suspend fun cancelTabInvitesBy(tabId: String, uid: String): Unit = throw AccountsUnavailableException()

    override suspend fun joinTab(tabId: String, uid: String, access: Map<String, Any>): Unit = throw AccountsUnavailableException()

    override suspend fun removeTabReader(tabId: String, uid: String): Unit = throw AccountsUnavailableException()

    override suspend fun fetchTabAccess(tabId: String): List<SharingRules.Access> = throw AccountsUnavailableException()

    override suspend fun fetchTabAccess(tabId: String, uid: String): SharingRules.Access? = throw AccountsUnavailableException()

    override suspend fun shareTabVia(tabId: String, playlistId: String): Unit = throw AccountsUnavailableException()
}

/** No store to buy Pro from: there's no product, and never a purchase */
object NoProPurchases : ProPurchases {
    override val sellsPro: Boolean = false

    override val isStoreInstalled: Boolean = false

    override val product: StateFlow<ProPurchases.Product?> = MutableStateFlow<ProPurchases.Product?>(null).asStateFlow()

    override val purchase: StateFlow<ProPurchases.Purchase?> = MutableStateFlow<ProPurchases.Purchase?>(null).asStateFlow()

    override val purchaseFailed: StateFlow<Boolean> = MutableStateFlow(false).asStateFlow()

    override fun start() {}

    override fun launchPurchase(host: UiHost, obfuscatedAccountId: String, plan: ProPlan): Boolean = false
}
