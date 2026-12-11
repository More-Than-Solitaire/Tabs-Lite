package com.gbros.tabslite.testing

import kotlin.time.Clock

import com.gbros.tabslite.data.AccountAuth
import com.gbros.tabslite.data.AccountFunctions
import com.gbros.tabslite.data.AccountUser
import com.gbros.tabslite.data.EntitlementSource
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map

/**
 * An in-memory stand-in for the account backend: who's signed in on this device, the Pro
 * entitlements (`entitlements/{uid}`) and the account functions. Like [FakeTabsBackend] it behaves
 * like the real server rather than recording calls: linking a purchase grants Pro, and a purchase
 * can only be linked to one account.
 */
class FakeAccountServer : AccountAuth, EntitlementSource, AccountFunctions {

    private val signedIn = MutableStateFlow<AccountUser?>(null)
    private val entitlements = MutableStateFlow<Map<String, Map<String, Any?>>>(emptyMap())
    private val purchaseOwners = mutableMapOf<String, String>()  // purchase token to the uid it's linked to
    private val purchaseBuyers = mutableMapOf<String, String>()  // purchase token to the uid signed in when it was bought

    /**
     * The accounts that have been deleted
     */
    val deletedAccounts = mutableSetOf<String>()

    //#region what happens on the server

    /**
     * Sign this device in as [uid] (or out, for null), as a session restored at startup would
     */
    fun signInAs(uid: String?) {
        signedIn.value = uid?.let { AccountUser(it, email = "$it@example.com", displayName = it.replaceFirstChar(Char::uppercase)) }
    }

    /**
     * Give [uid] Pro until [expiresAtMs], as buying it on the website or a manual grant does
     */
    fun grantPro(uid: String, expiresAtMs: Long = Clock.System.now().toEpochMilliseconds() + YEAR_MS, source: String = "manual") {
        setEntitlement(uid, active = true, expiresAtMs = expiresAtMs, source = source)
    }

    /**
     * [uid]'s subscription ends: it lapses, keeping its last end date
     */
    fun endPro(uid: String) {
        val current = entitlements.value[uid] ?: return
        entitlements.value += uid to (current + ("active" to false))
    }

    /**
     * The purchase with [purchaseToken] is already linked to [uid]
     */
    fun linkedPurchase(purchaseToken: String, uid: String) {
        purchaseOwners[purchaseToken] = uid
    }

    /**
     * The purchase with [purchaseToken] was bought while [uid] was signed in, so it carries that
     * account's ID (Play's obfuscatedAccountId, the App Store's appAccountToken)
     */
    fun boughtBy(purchaseToken: String, uid: String) {
        purchaseBuyers[purchaseToken] = uid
    }

    /**
     * Whether [uid] has Pro now, as the Firestore rules' `isEntitled` checks
     */
    fun hasPro(uid: String): Boolean {
        val entitlement = entitlements.value[uid] ?: return false
        return entitlement["active"] == true && ((entitlement["expiresAt"] as? Long) ?: 0L) > Clock.System.now().toEpochMilliseconds()
    }

    private fun setEntitlement(uid: String, active: Boolean, expiresAtMs: Long, source: String) {
        entitlements.value += uid to mapOf(
            "active" to active,
            "expiresAt" to expiresAtMs,
            "tier" to "plus",
            "sources" to mapOf(source to mapOf("active" to active, "expiresAt" to expiresAtMs)),
        )
    }

    //#endregion

    //#region AccountAuth

    override val currentUser: StateFlow<AccountUser?> = signedIn.asStateFlow()

    override suspend fun signInWithGoogleIdToken(idToken: String) {
        val email = idToken.removePrefix(FakeGoogleSignIn.TOKEN_PREFIX)
        signedIn.value = AccountUser(uid = "google-$email", email = email)
    }

    override suspend fun sendSignInLinkToEmail(email: String, continueUrl: String) {}

    override fun isSignInWithEmailLink(link: String): Boolean = link.startsWith(EMAIL_LINK_PREFIX)

    override suspend fun signInWithEmailLink(email: String, link: String) {
        require(link == EMAIL_LINK_PREFIX + email) { "The email address doesn't match the sign-in link" }
        signedIn.value = AccountUser(uid = "email-$email", email = email)
    }

    override fun signOut() {
        signedIn.value = null
    }

    //#endregion

    //#region EntitlementSource

    override fun observe(uid: String): Flow<EntitlementSource.Update> = entitlements
        .map { all -> EntitlementSource.Update.Loaded(all[uid]) }
        .distinctUntilChanged()

    //#endregion

    //#region AccountFunctions

    override suspend fun linkPlayPurchase(purchaseToken: String, productId: String) = link(purchaseToken, "google_play")

    override suspend fun linkAppStorePurchase(signedTransaction: String) = link(signedTransaction, "app_store")

    private fun link(purchaseToken: String, source: String) {
        val uid = signedIn.value?.uid ?: throw AccountFunctions.FunctionException("UNAUTHENTICATED", "Sign in first")
        val buyer = purchaseBuyers[purchaseToken]
        if (buyer != null && buyer != uid) {
            throw AccountFunctions.FunctionException(AccountFunctions.FunctionException.PERMISSION_DENIED, "This purchase was made from a different account.")
        }
        val owner = purchaseOwners.getOrPut(purchaseToken) { uid }
        if (owner != uid) {
            throw AccountFunctions.FunctionException(AccountFunctions.FunctionException.ALREADY_EXISTS, "This purchase belongs to another account")
        }
        grantPro(uid, source = source)
    }

    override suspend fun deleteAccount() {
        val uid = signedIn.value?.uid ?: throw AccountFunctions.FunctionException("UNAUTHENTICATED", "Sign in first")
        deletedAccounts += uid
        entitlements.value -= uid
    }

    //#endregion

    companion object {
        private const val YEAR_MS = 365L * 24 * 60 * 60 * 1000

        /**
         * Email sign-in links are this followed by the address they were sent to
         */
        const val EMAIL_LINK_PREFIX = "https://tabslite.firebaseapp.com/__/auth/links?email="
    }
}
