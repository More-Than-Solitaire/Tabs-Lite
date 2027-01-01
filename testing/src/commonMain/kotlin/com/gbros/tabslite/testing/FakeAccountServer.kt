package com.gbros.tabslite.testing

import kotlin.time.Clock
import kotlin.time.Duration.Companion.days
import kotlin.time.Instant

import com.gbros.tabslite.data.AccountAuth
import com.gbros.tabslite.data.AccountFunctions
import com.gbros.tabslite.data.AccountUser
import com.gbros.tabslite.data.EntitlementSource
import com.gbros.tabslite.data.OwnSponsorship
import com.gbros.tabslite.data.Passkey
import com.gbros.tabslite.data.Sponsorship
import com.gbros.tabslite.data.SponsorshipSource
import com.gbros.tabslite.data.TvSignInCode
import com.gbros.tabslite.data.TvSignInPoll
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.emitAll
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.map

/**
 * An in-memory stand-in for the account backend: who's signed in on this device, the Pro entitlements and the account functions.
 * Like [FakeTabsBackend] it behaves like the real server: linking a purchase grants Pro, and it can only be linked to one account.
 */
class FakeAccountServer : AccountAuth, EntitlementSource, AccountFunctions, SponsorshipSource {

    private val signedIn = MutableStateFlow<AccountUser?>(null)
    private val entitlements = MutableStateFlow<Map<String, Map<String, Any?>>>(emptyMap())
    private val purchaseOwners = mutableMapOf<String, String>()  // purchase token to the uid it's linked to
    private val purchaseBuyers = mutableMapOf<String, String>()  // purchase token to the uid signed in when it was bought

    /**
     * The accounts that have been deleted
     */
    val deletedAccounts = mutableSetOf<String>()

    /** Whether email sign-in links have expired */
    var linksExpired = false

    //#region what happens on the server

    /**
     * Sign this device in as [uid] (or out, for null), as a session restored at startup would
     */
    fun signInAs(uid: String?) = signIn(uid?.let { AccountUser(it, email = "$it@example.com", displayName = it.replaceFirstChar(Char::uppercase)) })

    /** Sign this device in as [user], or out for null */
    fun signIn(user: AccountUser?) {
        signedIn.value = user
    }

    /**
     * Give [uid] Pro until [expiresAtMs], as buying it on the website or a manual grant does
     */
    fun grantPro(uid: String, expiresAtMs: Long = Clock.System.now().toEpochMilliseconds() + YEAR_MS, source: String = "manual") {
        setEntitlement(uid, active = true, expiresAtMs = expiresAtMs, source = source)
    }

    /** The maintainer makes [uid] an admin, or no longer one: its entitlement says so, whether or not it has Pro */
    fun makeAdmin(uid: String, isAdmin: Boolean = true) {
        val current = entitlements.value[uid] ?: mapOf("active" to false, "tier" to "plus", "sources" to emptyMap<String, Any>())
        entitlements.value += uid to if (isAdmin) current + ("admin" to true) else current - "admin"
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

    private fun setEntitlement(uid: String, active: Boolean, expiresAtMs: Long, source: String, extra: Map<String, Any> = emptyMap()) {
        val others = (entitlements.value[uid]?.get("sources") as? Map<*, *>).orEmpty()
        val admin = entitlements.value[uid]?.filterKeys { it == "admin" }.orEmpty()
        entitlements.value += uid to summarize(others + (source to mapOf("active" to active, "expiresAt" to expiresAtMs) + extra)) + admin
    }

    /** The entitlement that [sources] add up to, as the backend's `summarizeSources` */
    private fun summarize(sources: Map<*, *>): Map<String, Any?> {
        val active = sources.values.map { it as Map<*, *> }.filter { it["active"] == true }
        val ends = active.ifEmpty { sources.values.map { it as Map<*, *> } }.map { it["expiresAt"] as Long }
        return mapOf("active" to active.isNotEmpty(), "expiresAt" to ends.max(), "tier" to "plus", "sources" to sources)
    }

    //#endregion

    //#region sponsoring Pro for everyone

    /** Who sponsors Pro, by ID */
    private val sponsorships = mutableMapOf<String, Sponsorship>()

    /** The account that paid for each sponsorship, by ID */
    private val sponsorUids = mutableMapOf<String, String>()

    /** The accounts that thanked each sponsor, by sponsorship ID */
    val thanks = mutableMapOf<String, MutableSet<String>>()

    /** The sponsorships linked from this device's store: the product and the name typed */
    val linkedSponsorships = mutableListOf<Pair<String, String>>()

    /** How many times who sponsors Pro has been read */
    var sponsorshipReads = 0
        private set

    /**
     * [by] pays for Pro for everyone until [endsAtMs]. The accounts that have an entitlement get it now, and others
     * when their app asks ([claimSponsoredPro]). [name] shows once [approveSponsor] is called.
     */
    fun sponsorPro(id: String, endsAtMs: Long, by: String = "sponsor-$id", renews: Boolean = false) {
        val ends = Instant.fromEpochMilliseconds(endsAtMs)
        sponsorships[id] = Sponsorship(id, sponsorships[id]?.name, endsAt = ends, proUntil = if (renews) ends + 3.days else ends)
        sponsorUids[id] = by
        (entitlements.value.keys + by).forEach(::giveSponsoredPro)
    }

    /** The maintainer approves [name] as the name of the sponsorship [id] */
    fun approveSponsor(id: String, name: String) {
        sponsorships[id] = sponsorships.getValue(id).copy(name = name)
    }

    /** An admin sponsors Pro for only [uid] until [endsAtMs], as the sponsorship [id], from [name] or without saying who */
    fun sponsorAccount(uid: String, id: String, endsAtMs: Long, name: String? = "Tabs Lite staff") =
        setEntitlement(uid, active = true, expiresAtMs = endsAtMs, source = "account_sponsor", extra = buildMap {
            put("id", id)
            if (name != null) put("name", name)
        })

    /** The sponsorships of only their own account that each account said thanks for, by uid */
    val accountThanks = mutableMapOf<String, MutableSet<String>>()

    private fun giveSponsoredPro(uid: String) {
        val until = sponsorships.values.maxOfOrNull { it.proUntil } ?: return
        val extra = if (uid in sponsorUids.values) mapOf("isSponsor" to true) else emptyMap()
        setEntitlement(uid, active = true, expiresAtMs = until.toEpochMilliseconds(), source = "sponsor", extra = extra)
    }

    override suspend fun active(now: Instant): List<Sponsorship> {
        sponsorshipReads++
        if (unreachable) throw IllegalStateException("Fake server: unreachable")
        return sponsorships.values.filter { it.proUntil > now }
    }

    override suspend fun thank(sponsorshipId: String, uid: String) {
        thanks.getOrPut(sponsorshipId) { mutableSetOf() } += uid
    }

    override suspend fun thankForAccount(sponsorshipId: String, uid: String) {
        accountThanks.getOrPut(uid) { mutableSetOf() } += sponsorshipId
    }

    override suspend fun claimSponsoredPro() {
        giveSponsoredPro(requireNotNull(signedIn.value).uid)
    }

    override suspend fun linkPlaySponsorship(purchaseToken: String, productId: String, name: String) {
        if (unreachable) throw AccountFunctions.FunctionException("UNAVAILABLE", "Try again")
        val uid = signedIn.value?.uid ?: throw AccountFunctions.FunctionException("UNAUTHENTICATED", "Sign in first")
        val buyer = purchaseBuyers[purchaseToken]
        if (buyer != null && buyer != uid) throw AccountFunctions.FunctionException(AccountFunctions.FunctionException.PERMISSION_DENIED, "Another account's")
        linkedSponsorships += productId to name
        sponsorPro(purchaseToken, Clock.System.now().toEpochMilliseconds() + YEAR_MS, by = uid, renews = productId == "tabslite_sponsor_yearly")
    }

    override suspend fun mySponsorships(): List<OwnSponsorship> = sponsorships.values.filter { sponsorUids[it.id] == signedIn.value?.uid }.map {
        OwnSponsorship(
            id = it.id, endsAt = it.endsAt, isActive = true, renews = it.proUntil > it.endsAt, isFromGooglePlay = true, name = it.name,
            nameStatus = if (it.name == null) OwnSponsorship.NameStatus.Waiting else OwnSponsorship.NameStatus.Approved, thanks = thanks[it.id]?.size ?: 0,
        )
    }

    //#endregion

    //#region AccountAuth

    /** What emailing a sign-in link fails with, or null if it works */
    var emailFailure: Exception? = null

    override val currentUser: StateFlow<AccountUser?> = signedIn.asStateFlow()

    override suspend fun signInWithGoogleIdToken(idToken: String) {
        val email = idToken.removePrefix(FakeGoogleSignIn.TOKEN_PREFIX)
        signedIn.value = AccountUser(uid = "google-$email", email = email)
    }

    override suspend fun sendSignInLinkToEmail(email: String, continueUrl: String) {
        emailFailure?.let { throw it }
    }

    override fun isSignInWithEmailLink(link: String): Boolean = link.startsWith(EMAIL_LINK_PREFIX)

    override suspend fun signInWithEmailLink(email: String, link: String) {
        if (linksExpired) throw AccountAuth.LinkUnusableException("The link has expired")
        if (link != EMAIL_LINK_PREFIX + email) throw AccountAuth.InvalidEmailException()
        signedIn.value = AccountUser(uid = "email-$email", email = email)
    }

    override fun signOut() {
        signedIn.value = null
    }

    //#endregion

    //#region EntitlementSource

    /**
     * Whether listening to an entitlement fails, as a Firestore listen refused by the server does:
     * the listen reports [EntitlementSource.Update.Failed] once and then never anything again
     */
    var entitlementListenFails = false

    /** Whether a listen that fails first gives an entitlement from the device's cache (that there's none) */
    var entitlementCached = false

    /** How long an entitlement takes to load, in ms */
    var entitlementDelayMs = 0L

    /** How many times an entitlement has been listened to */
    var entitlementListens = 0
        private set

    override fun observe(uid: String): Flow<EntitlementSource.Update> = flow {
        entitlementListens++
        delay(entitlementDelayMs)
        if (entitlementListenFails) {
            if (entitlementCached) emit(EntitlementSource.Update.Loaded(null))
            emit(EntitlementSource.Update.Failed)
            awaitCancellation()
        }
        emitAll(entitlements.map { all -> EntitlementSource.Update.Loaded(all[uid]) }.distinctUntilChanged())
    }

    //#endregion

    //#region AccountFunctions

    /** The products of the Play purchases linked, oldest first */
    val linkedPlayProductIds = mutableListOf<String>()

    override suspend fun linkPlayPurchase(purchaseToken: String, productId: String) {
        linkedPlayProductIds += productId
        link(purchaseToken, "google_play")
    }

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
        if (unreachable) throw AccountFunctions.FunctionException("UNAVAILABLE", "Fake server: unreachable")
        deletedAccounts += uid  // at once; the answer takes a moment
        delay(1_000)
        entitlements.value -= uid  // last, and before the answer arrives
        delay(1_000)
    }

    /** A TV waiting to be signed in: the account that approved it, if one has */
    private class PendingTv(val code: TvSignInCode, var approvedBy: String? = null, var expired: Boolean = false)

    private val pendingTvs = mutableListOf<PendingTv>()

    /** Whether the functions can't be reached */
    var unreachable = false

    /** The codes TVs were given, oldest first */
    val tvCodes: List<String> get() = pendingTvs.map { it.code.userCode }

    /** Somebody approves [userCode] on another device, signed in as [uid] */
    fun approveTvElsewhere(userCode: String, uid: String) {
        pendingTvs.first { it.code.userCode == userCode }.approvedBy = uid
    }

    override suspend fun startTvSignIn(): TvSignInCode {
        if (unreachable) throw AccountFunctions.FunctionException("UNAVAILABLE", "Try again")
        // letters only, each code different
        val code = "BCDFGHJ" + "KLMNPQRSTVWXZ"[pendingTvs.size % 13]
        return TvSignInCode(secret = "secret-${pendingTvs.size}", userCode = code, expiresInSeconds = 600, pollIntervalSeconds = 5)
            .also { pendingTvs += PendingTv(it) }
    }

    override suspend fun pollTvSignIn(secret: String): TvSignInPoll {
        if (unreachable) throw AccountFunctions.FunctionException("UNAVAILABLE", "Try again")
        val tv = pendingTvs.firstOrNull { it.code.secret == secret && !it.expired } ?: return TvSignInPoll.Expired
        val uid = tv.approvedBy ?: return TvSignInPoll.Pending
        tv.expired = true  // the token is given out once
        return TvSignInPoll.Approved(CUSTOM_TOKEN_PREFIX + uid)
    }

    override suspend fun approveTvSignIn(userCode: String) {
        val uid = signedIn.value?.uid ?: throw AccountFunctions.FunctionException("UNAUTHENTICATED", "Sign in first")
        val tv = pendingTvs.firstOrNull { it.code.userCode == userCode && !it.expired }
            ?: throw AccountFunctions.FunctionException(AccountFunctions.FunctionException.NOT_FOUND, "No TV has this code")
        if (tv.approvedBy != null) throw AccountFunctions.FunctionException(AccountFunctions.FunctionException.FAILED_PRECONDITION, "Approved already")
        tv.approvedBy = uid
    }

    /** Every account's passkeys, with the uid each signs in to */
    private val passkeys = mutableListOf<Pair<String, Passkey>>()

    /** Whether the user signed in too long ago to add a passkey */
    var signInIsOld = false

    /** Somebody adds the passkey [id] to [uid] on another device */
    fun addPasskeyElsewhere(uid: String, id: String, name: String) {
        passkeys += uid to Passkey(id, name, createdAt = Clock.System.now(), lastUsedAt = null)
    }

    override suspend fun startPasskeySignIn(): String {
        if (unreachable) throw AccountFunctions.FunctionException("UNAVAILABLE", "Try again")
        return "{}"
    }

    override suspend fun finishPasskeySignIn(answer: String): String {
        val owner = passkeys.firstOrNull { it.second.id == answer }?.first
            ?: throw AccountFunctions.FunctionException(AccountFunctions.FunctionException.PERMISSION_DENIED, "That passkey doesn't work")
        return CUSTOM_TOKEN_PREFIX + owner
    }

    override suspend fun startPasskeyRegistration(): String {
        if (unreachable) throw AccountFunctions.FunctionException("UNAVAILABLE", "Try again")
        if (signInIsOld) throw AccountFunctions.FunctionException(AccountFunctions.FunctionException.FAILED_PRECONDITION, "Sign in again")
        val existing = listPasskeys()
        if (existing.size >= 10) throw AccountFunctions.FunctionException(AccountFunctions.FunctionException.RESOURCE_EXHAUSTED, "Too many")
        return existing.joinToString { it.id }
    }

    override suspend fun finishPasskeyRegistration(answer: String, name: String): Passkey {
        addPasskeyElsewhere(requireNotNull(signedIn.value).uid, answer, name)
        return passkeys.last().second
    }

    override suspend fun listPasskeys(): List<Passkey> {
        if (unreachable) throw AccountFunctions.FunctionException("UNAVAILABLE", "Try again")
        return passkeys.filter { it.first == signedIn.value?.uid }.map { it.second }
    }

    override suspend fun deletePasskey(id: String) {
        if (unreachable) throw AccountFunctions.FunctionException("UNAVAILABLE", "Try again")
        passkeys.removeAll { (uid, passkey) -> uid == signedIn.value?.uid && passkey.id == id }
    }

    /** Whose push messages each device gets, by installation ID */
    val pushDevices = mutableMapOf<String, String>()

    /** The accounts that turned review emails off */
    val withoutReviewEmails = mutableSetOf<String>()

    /** How long the calls about push devices take, in ms */
    var pushCallDelayMs = 0L

    /** The signed in user's ID, for a call that needs one and the server to be reachable */
    private suspend fun pushCaller(): String {
        delay(pushCallDelayMs)
        if (unreachable) throw AccountFunctions.FunctionException("UNAVAILABLE", "Try again")
        return signedIn.value?.uid ?: throw AccountFunctions.FunctionException("UNAUTHENTICATED", "Sign in first")
    }

    override suspend fun registerPushDevice(installationId: String) {
        pushDevices[installationId] = pushCaller()
    }

    override suspend fun unregisterPushDevice(installationId: String) {
        val uid = pushCaller()
        if (pushDevices[installationId] == uid) pushDevices -= installationId
    }

    override suspend fun setReviewEmails(enabled: Boolean) {
        val uid = pushCaller()
        if (enabled) withoutReviewEmails -= uid else withoutReviewEmails += uid
    }

    override suspend fun signInWithCustomToken(token: String) = signInAs(token.removePrefix(CUSTOM_TOKEN_PREFIX))

    //#endregion

    companion object {
        private const val CUSTOM_TOKEN_PREFIX = "custom-token-"
        private const val YEAR_MS = 365L * 24 * 60 * 60 * 1000

        /**
         * Email sign-in links are this followed by the address they were sent to
         */
        const val EMAIL_LINK_PREFIX = "https://tabslite.firebaseapp.com/__/auth/links?email="
    }
}
