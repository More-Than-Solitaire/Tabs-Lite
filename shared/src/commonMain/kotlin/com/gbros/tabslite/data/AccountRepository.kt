package com.gbros.tabslite.data

import com.gbros.tabslite.utilities.AppLog
import com.gbros.tabslite.utilities.ErrorReports
import com.gbros.tabslite.utilities.TAG
import com.gbros.tabslite.utilities.UsageMetrics
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.takeWhile
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.async
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import org.kotlincrypto.hash.sha2.SHA256
import kotlin.coroutines.cancellation.CancellationException
import kotlin.time.Clock
import kotlin.time.Duration.Companion.minutes
import kotlin.time.Duration.Companion.seconds
import kotlin.time.Instant

/**
 * Tabs Lite Pro accounts: signing in, the account's Pro entitlement, and linking a store purchase
 * to the account.
 *
 * Anyone can sign in for free; Pro only gates features. The backend writes `entitlements/{uid}`
 * after verifying a purchase (`linkPlayPurchase` for Play; other stores later), and [isPlus] is the
 * gate every Pro feature checks. When a subscription ends the account stays, it just loses Pro.
 *
 * The platform's services are reached only through [auth], [googleSignIn], [entitlements],
 * [functions] and [purchases], and only once [start] is called (or an action needs them).
 *
 * @property accountsAvailable whether this edition has accounts at all
 * ([com.gbros.tabslite.Edition.accountsAvailable]). Without them the services are the `No*`
 * stand-ins (`NoAccounts.kt`), so nobody is ever signed in or Pro, and screens hide sign-in and
 * Pro features rather than locking them.
 */
class AccountRepository(
    private val dataAccess: DataAccess,
    private val scope: CoroutineScope,
    private val auth: AccountAuth,
    private val googleSignIn: GoogleSignIn,
    private val entitlements: EntitlementSource,
    private val functions: AccountFunctions,
    private val purchases: ProPurchases,
    val accountsAvailable: Boolean = true,
    private val clock: Clock = Clock.System,
    /**
     * Waits until [clock] reaches the time given. A coroutine delay, which (like any timer) doesn't
     * count time the device spends asleep.
     */
    private val waitUntil: suspend (Instant) -> Unit = { time ->
        val wait = time - clock.now()
        if (wait.isPositive()) delay(wait)
    },
) {
    /**
     * Whether Tabs Lite Pro features are shown at all, locked or not
     * ([com.gbros.tabslite.Edition.proAvailable])
     */
    val proAvailable: Boolean get() = accountsAvailable

    private var initialized = false

    /**
     * The purchases already being linked or linked, so each is tried once. Purchase updates and
     * the linking work reach it from different threads, so it only changes with atomic updates.
     */
    private val attemptedPurchaseTokens = MutableStateFlow<Set<String>>(emptySet())

    /**
     * Record that [token] is being linked
     *
     * @return false if it already was
     */
    private fun markAttempted(token: String): Boolean {
        while (true) {
            val current = attemptedPurchaseTokens.value
            if (token in current) return false
            if (attemptedPurchaseTokens.compareAndSet(current, current + token)) return true
        }
    }

    /**
     * The Pro entitlement stored by the backend for the signed in account
     */
    data class Entitlement(
        val active: Boolean,
        val expiresAt: Instant?,
        /**
         * Whether Pro was granted manually with no end date (`sources.manual.unlimited` on the backend)
         */
        val hasNoEndDate: Boolean = false,
        /**
         * Whether the account has a Google Play subscription, current or lapsed, that Play can manage
         */
        val hasPlaySubscription: Boolean = false,
        /**
         * Whether the account has an App Store subscription, current or lapsed, that the App Store can manage
         */
        val hasAppStoreSubscription: Boolean = false,
        /**
         * Whether a store subscription (Play, the App Store or the website's) may renew it, which
         * the backend records when the store tells it, a little after [expiresAt]
         */
        val renews: Boolean = hasPlaySubscription || hasAppStoreSubscription,
    ) {
        /**
         * When this entitlement stops granting Pro, or null if it doesn't grant it. A renewing
         * subscription is given [RENEWAL_GRACE] past [expiresAt] for its renewal to arrive, so Pro
         * doesn't go off and back on while it does.
         */
        val proEndsAt: Instant? get() = expiresAt?.takeIf { active }?.let { if (renews) it + RENEWAL_GRACE else it }

        /**
         * Whether this entitlement grants Pro at [now]
         */
        fun grantsProAt(now: Instant): Boolean = proEndsAt?.let { now < it } ?: false

        /**
         * Whether this entitlement grants Pro right now
         */
        val isCurrent: Boolean get() = grantsProAt(Clock.System.now())

        companion object {
            /**
             * Read an `entitlements/{uid}` document, with `expiresAt` in epoch milliseconds
             */
            fun fromDocument(fields: Map<String, Any?>): Entitlement {
                val sources = fields["sources"] as? Map<*, *>
                val manual = sources?.get("manual") as? Map<*, *>
                return Entitlement(
                    active = fields["active"] as? Boolean ?: false,
                    expiresAt = (fields["expiresAt"] as? Number)?.toLong()?.let(Instant::fromEpochMilliseconds),
                    hasNoEndDate = manual?.get("active") == true && manual["unlimited"] == true,
                    hasPlaySubscription = sources?.containsKey("google_play") == true,
                    hasAppStoreSubscription = sources?.containsKey("app_store") == true,
                    renews = listOf("google_play", "app_store", "stripe").any { sources?.containsKey(it) == true },
                )
            }

            /**
             * How long past its end a renewing subscription still counts, for the store's renewal
             * to reach the backend
             */
            val RENEWAL_GRACE = 10.minutes
        }
    }

    /**
     * Progress of linking this device's store purchase to the signed in account
     */
    sealed class LinkState {
        data object Idle : LinkState()
        data object Linking : LinkState()
        data object Linked : LinkState()

        /**
         * The purchase is already linked to a different account
         */
        data object BelongsToAnotherAccount : LinkState()

        /**
         * Linking failed for another reason (e.g. no internet). It's retried on the next app start
         * or sign-in.
         */
        data class Failed(val message: String?) : LinkState()
    }

    private val _currentUser = MutableStateFlow<AccountUser?>(null)

    /**
     * The signed in user, or null if signed out
     */
    val currentUser: StateFlow<AccountUser?> = _currentUser.asStateFlow()

    private val _signedInUid = MutableStateFlow<String?>(null)

    /**
     * The signed in user's ID, or null if signed out. Use this rather than [currentUser] for
     * features that only need to know whether (and who) someone is signed in.
     */
    val signedInUid: StateFlow<String?> = _signedInUid.asStateFlow()

    private val _entitlement = MutableStateFlow<Entitlement?>(null)

    /**
     * The signed in account's Pro entitlement, or null if there's none or nobody is signed in
     */
    val entitlement: StateFlow<Entitlement?> = _entitlement.asStateFlow()

    private val _isPlus = MutableStateFlow(false)

    /**
     * Whether the signed in account has an active Tabs Lite Pro subscription. Gate Pro features on
     * this.
     */
    val isPlus: StateFlow<Boolean> = _isPlus.asStateFlow()

    /**
     * Whether the signed in account's entitlement has loaded (from the server or the device's cache)
     */
    private val entitlementLoaded = MutableStateFlow(false)

    /**
     * Whose entitlement to watch: the signed in user's, set together with resetting the entitlement
     */
    private val entitlementUid = MutableStateFlow<String?>(null)

    /**
     * Whether listening to the signed in account's entitlement failed and hasn't recovered, so
     * [isPlus] may be out of date
     */
    private val entitlementListenFailed = MutableStateFlow(false)

    /**
     * Raised to start listening to the entitlement again after it failed
     */
    private val entitlementRestarts = MutableStateFlow(0)

    private val _linkState = MutableStateFlow<LinkState>(LinkState.Idle)

    /**
     * Progress of linking this device's store purchase to the signed in account
     */
    val linkState: StateFlow<LinkState> = _linkState.asStateFlow()

    /**
     * The Pro subscription's store listing, including its localized price. Null until it loads, or
     * if the store isn't available.
     */
    val plusProduct: StateFlow<ProPurchases.Product?> get() = purchases.product

    /**
     * The completed Pro purchase on this device's store account, if any. It's linked to the signed
     * in account automatically.
     */
    val purchase: StateFlow<ProPurchases.Purchase?> get() = purchases.purchase

    /**
     * Whether the last store purchase of Pro failed (not cancelled), so the user can be pointed to
     * buying it on the website instead
     */
    val purchaseFailed: StateFlow<Boolean> get() = purchases.purchaseFailed

    /**
     * Whether Google sign-in is set up in this build
     */
    val isGoogleSignInAvailable: Boolean get() = googleSignIn.isAvailable

    /**
     * Start watching the signed in user and their entitlement, and link any unlinked store purchase
     * once someone is signed in. Safe to call more than once.
     */
    fun start() {
        if (initialized) return
        initialized = true

        purchases.start()

        scope.launch {
            auth.currentUser.collect { user ->
                if (user?.uid != _currentUser.value?.uid) {
                    // forget the previous account's Pro before anyone sees the new account
                    _entitlement.value = null
                    _isPlus.value = false
                    entitlementLoaded.value = false
                    entitlementUid.value = user?.uid
                    entitlementListenFailed.value = false
                }
                _currentUser.value = user
                _signedInUid.value = user?.uid
                // signed in some other way (Google, say): the account screen only asks for a
                // sign-in link's address while signed out
                if (user != null) {
                    dismissPendingEmailLink()
                    // nor is an address that a link was once sent to, and never used, of any use now
                    forgetEmailedAddress()
                }
            }
        }

        // A listen that fails is over (Firestore removes the listener), so it's started again a few
        // times with a growing wait, then on the next return to the app (onAppForeground), for as
        // long as the same account stays signed in
        scope.launch {
            combine(entitlementUid, entitlementRestarts) { uid, _ -> uid }.collectLatest { uid ->
                if (uid == null) return@collectLatest
                var failures = 0
                while (true) {
                    var failed = false
                    entitlements.observe(uid)
                        .takeWhile { update -> (update !is EntitlementSource.Update.Failed).also { if (!it) failed = true } }
                        .collect { update ->
                            if (entitlementUid.value != uid) return@collect // signed out or switched account meanwhile
                            update as EntitlementSource.Update.Loaded
                            failures = 0
                            entitlementListenFailed.value = false
                            _entitlement.value = update.fields?.let(Entitlement::fromDocument)
                            recheckPro()
                            entitlementLoaded.value = true
                        }
                    if (!failed || entitlementUid.value != uid) return@collectLatest
                    // the last entitlement seen (or none) stands meanwhile
                    entitlementLoaded.value = true
                    entitlementListenFailed.value = true
                    if (failures >= ENTITLEMENT_RETRIES) return@collectLatest // until onAppForeground
                    delay(ENTITLEMENT_RETRY_DELAY * (1 shl failures))
                    failures++
                }
            }
        }

        // Pro that ends with no write to the entitlement (a manual grant with an end date, or a
        // subscription whose renewal never comes) ends when it's due. A timer doesn't count time
        // the device spends asleep, so it's also checked when the app comes back (onAppForeground).
        scope.launch {
            _entitlement.collectLatest { entitlement ->
                val end = entitlement?.proEndsAt ?: return@collectLatest
                waitUntil(end)
                recheckPro()
            }
        }

        // tag Sentry reports with whether someone is signed in and has Pro (never who they are)
        scope.launch {
            combine(signedInUid, isPlus) { uid, plus -> (uid != null) to plus }
                .distinctUntilChanged()
                .collect { (signedIn, plus) ->
                    ErrorReports.setContextTag("signed_in", signedIn.toString())
                    ErrorReports.setContextTag("pro", plus.toString())
                }
        }

        // link this device's purchase to the account whenever both exist and the account doesn't
        // have Pro yet. This covers buying before signing in, signing in later, and app restarts.
        scope.launch {
            combine(currentUser, purchases.purchase, isPlus, entitlementLoaded) { user, purchase, plus, loaded ->
                if (user != null && purchase != null && !plus && loaded) purchase else null
            }.collect { purchase ->
                // wait for the entitlement to load so already-linked accounts aren't re-linked on every start
                if (purchase != null && markAttempted(purchase.purchaseToken)) {
                    linkPurchase(purchase)
                }
            }
        }
    }

    /**
     * Whether the entitlement grants Pro now, as [isPlus]
     */
    private fun recheckPro() {
        _isPlus.value = _entitlement.value?.grantsProAt(clock.now()) ?: false
    }

    /**
     * The app came to the foreground: Pro that ended while it was away (or the device slept) ends
     */
    fun onAppForeground() {
        if (!initialized) return
        recheckPro()
        // listen again for an entitlement whose listening failed
        if (entitlementListenFailed.value) entitlementRestarts.update { it + 1 }
    }

    /**
     * Sign in with a Google account picked from the system's account picker
     *
     * @param host The screen to show the account picker over
     * @return null on success or if the user cancelled, otherwise an error message
     */
    suspend fun signInWithGoogle(host: UiHost): String? {
        if (!googleSignIn.isAvailable) return "Google sign-in isn't set up in this build"

        return try {
            when (val result = googleSignIn.requestIdToken(host)) {
                is GoogleSignIn.Result.Token -> {
                    auth.signInWithGoogleIdToken(result.idToken)
                    UsageMetrics.signInFinished("google", UsageMetrics.Outcome.SUCCESS)
                    null
                }
                is GoogleSignIn.Result.UnexpectedCredential -> {
                    ErrorReports.problem(TAG, "Unexpected credential type ${result.type}", "account.sign_in.google.credential_type")
                    UsageMetrics.signInFinished("google", UsageMetrics.Outcome.ERROR)
                    "Unexpected credential type"
                }
                GoogleSignIn.Result.Cancelled -> {
                    UsageMetrics.signInFinished("google", UsageMetrics.Outcome.CANCELLED)
                    null
                }
                GoogleSignIn.Result.NoAccount -> {
                    UsageMetrics.signInFinished("google", UsageMetrics.Outcome.UNAVAILABLE)
                    "No Google account found on this device. Add one in system settings, or sign in with an email link."
                }
            }
        } catch (ex: CancellationException) {
            throw ex
        } catch (ex: Exception) {
            ErrorReports.unexpected(TAG, "Google sign-in failed", ex, "account.sign_in.google")
            UsageMetrics.signInFinished("google", if (ErrorReports.isExpected(ex)) UsageMetrics.Outcome.OFFLINE else UsageMetrics.Outcome.ERROR)
            ex.message ?: ex.toString()
        }
    }

    /**
     * Sign in with Apple (iOS): the ID token and the raw nonce from `SignInWithAppleButton`
     *
     * @return null on success, otherwise an error message
     */
    suspend fun signInWithApple(idToken: String, rawNonce: String): String? {
        return try {
            auth.signInWithAppleIdToken(idToken, rawNonce)
            UsageMetrics.signInFinished("apple", UsageMetrics.Outcome.SUCCESS)
            null
        } catch (ex: CancellationException) {
            throw ex
        } catch (ex: Exception) {
            ErrorReports.unexpected(TAG, "Apple sign-in failed", ex, "account.sign_in.apple")
            UsageMetrics.signInFinished("apple", if (ErrorReports.isExpected(ex)) UsageMetrics.Outcome.OFFLINE else UsageMetrics.Outcome.ERROR)
            ex.message ?: ex.toString()
        }
    }

    /**
     * Email a passwordless sign-in link
     *
     * @return null on success, otherwise an error message
     */
    suspend fun sendEmailSignInLink(email: String): String? {
        return try {
            auth.sendSignInLinkToEmail(email.trim(), EMAIL_LINK_CONTINUE_URL)
            // remember the address so the link can complete sign-in when it opens the app
            dataAccess.upsert(Preference(Preference.PENDING_SIGN_IN_EMAIL, email.trim()))
            null
        } catch (ex: CancellationException) {
            throw ex
        } catch (ex: Exception) {
            AppLog.w(TAG, "Couldn't send the sign-in email", ex)
            ex.message ?: ex.toString()
        }
    }

    /**
     * Whether a link that opened the app is an email sign-in link
     */
    fun isEmailSignInLink(link: String?): Boolean = link != null && auth.isSignInWithEmailLink(link)

    /**
     * The outcome of opening an email sign-in link
     */
    sealed class EmailLinkResult {
        data object SignedIn : EmailLinkResult()

        /**
         * The link was requested on another device, so this one doesn't know which address it was
         * sent to. The link is kept in [pendingEmailLink] until the user enters their address.
         */
        data object NeedsEmail : EmailLinkResult()
        data class Failed(val message: String) : EmailLinkResult()
    }

    private val _pendingEmailLink = MutableStateFlow<String?>(null)

    /**
     * An email sign-in link that opened the app on a device that didn't request it, waiting for the
     * user to confirm their email address ([completeEmailSignInWithAddress]). Null when there's none.
     */
    val pendingEmailLink: StateFlow<String?> = _pendingEmailLink.asStateFlow()

    private val _emailLinkNeedsAccountScreen = MutableStateFlow(false)

    /**
     * Whether a [pendingEmailLink] just arrived and the account screen should open to ask for its
     * address. Set once per link: the navigation calls [accountScreenOpenedForEmailLink] once it has
     * opened the screen, so recreating the activity doesn't open it again.
     */
    val emailLinkNeedsAccountScreen: StateFlow<Boolean> = _emailLinkNeedsAccountScreen.asStateFlow()

    /**
     * The account screen was opened (or was already open) for [pendingEmailLink]
     */
    fun accountScreenOpenedForEmailLink() {
        _emailLinkNeedsAccountScreen.value = false
    }

    /**
     * Forget [pendingEmailLink], when the user leaves the account screen without finishing signing
     * in with it, or signs in another way
     */
    fun dismissPendingEmailLink() {
        _pendingEmailLink.value = null
        _emailLinkNeedsAccountScreen.value = false
    }

    /**
     * Finish signing in with an email link that opened the app. If the link was requested on this
     * device, the address it was sent to is remembered and sign-in finishes right away; otherwise
     * the link waits in [pendingEmailLink] for the user to enter their address. It also does if the
     * remembered address isn't the one it was sent to (that was another link, never used).
     */
    suspend fun completeEmailSignIn(link: String): EmailLinkResult {
        val email = dataAccess.getPreferenceValue(Preference.PENDING_SIGN_IN_EMAIL)
        if (email.isNullOrBlank()) return askForAddress(link)
        val failure = signInWithEmailLink(email, link) ?: return EmailLinkResult.SignedIn
        if (!failure.mayBeWrongAddress) return EmailLinkResult.Failed(failure.message)
        forgetEmailedAddress()
        return askForAddress(link)
    }

    private fun askForAddress(link: String): EmailLinkResult {
        // the account screen only asks for an address while signed out
        if (auth.currentUser.value != null) {
            return EmailLinkResult.Failed("you're already signed in")
        }
        _pendingEmailLink.value = link
        _emailLinkNeedsAccountScreen.value = true
        return EmailLinkResult.NeedsEmail
    }

    private suspend fun forgetEmailedAddress() {
        if (!dataAccess.getPreferenceValue(Preference.PENDING_SIGN_IN_EMAIL).isNullOrBlank()) {
            dataAccess.upsert(Preference(Preference.PENDING_SIGN_IN_EMAIL, ""))
        }
    }

    /**
     * Finish signing in with [pendingEmailLink] using the address the user entered. The backend
     * checks the address matches the one the link was sent to.
     *
     * @return null on success, otherwise an error message
     */
    suspend fun completeEmailSignInWithAddress(email: String): String? {
        val link = _pendingEmailLink.value ?: return "This sign-in link has already been used"
        return signInWithEmailLink(email.trim(), link)?.message
    }

    /** @property mayBeWrongAddress Whether the link might work with another address */
    private class EmailLinkFailure(val message: String, val mayBeWrongAddress: Boolean)

    private suspend fun signInWithEmailLink(email: String, link: String): EmailLinkFailure? {
        return try {
            auth.signInWithEmailLink(email, link)
            dataAccess.upsert(Preference(Preference.PENDING_SIGN_IN_EMAIL, ""))
            _pendingEmailLink.value = null
            UsageMetrics.signInFinished("email_link", UsageMetrics.Outcome.SUCCESS)
            null
        } catch (ex: CancellationException) {
            throw ex
        } catch (ex: Exception) {
            // usually an expired or already used link
            AppLog.w(TAG, "Email link sign-in failed", ex)
            val offline = ErrorReports.isExpected(ex)
            UsageMetrics.signInFinished("email_link", if (offline) UsageMetrics.Outcome.OFFLINE else UsageMetrics.Outcome.ERROR)
            EmailLinkFailure(ex.message ?: ex.toString(), mayBeWrongAddress = !offline && ex !is AccountAuth.LinkUnusableException)
        }
    }

    /**
     * Sign in on this TV with a code the user approves on another device. Collect it while the code is on
     * screen; see [TvSignInState] for what it goes through.
     */
    fun tvSignIn(): Flow<TvSignInState> = tvSignIn(functions, auth)

    /**
     * Sign the TV that shows [code] in to this account
     */
    suspend fun approveTvSignIn(code: String): TvApproval = try {
        functions.approveTvSignIn(TvSignIn.normalizeCode(code))
        TvApproval.Approved
    } catch (ex: CancellationException) {
        throw ex
    } catch (ex: AccountFunctions.FunctionException) {
        when (ex.code) {
            AccountFunctions.FunctionException.NOT_FOUND, AccountFunctions.FunctionException.INVALID_ARGUMENT -> TvApproval.WrongCode
            AccountFunctions.FunctionException.FAILED_PRECONDITION -> TvApproval.AlreadyApproved
            else -> {
                AppLog.w(TAG, "Couldn't approve a TV's code (${ex.code})", ex)
                TvApproval.Failed
            }
        }
    } catch (ex: Exception) {
        ErrorReports.unexpected(TAG, "Couldn't approve a TV's code", ex, "account.approve_tv")
        TvApproval.Failed
    }

    /**
     * Ask the backend to verify this device's store purchase and grant Pro to the signed in account
     */
    private suspend fun linkPurchase(purchase: ProPurchases.Purchase) {
        val purchaseToken = purchase.purchaseToken
        _linkState.value = LinkState.Linking
        try {
            when (purchase.store) {
                ProPurchases.Store.GooglePlay -> functions.linkPlayPurchase(purchaseToken, PLUS_PRODUCT_ID)
                ProPurchases.Store.AppStore -> functions.linkAppStorePurchase(purchaseToken)
            }
            _linkState.value = LinkState.Linked
        } catch (ex: AccountFunctions.FunctionException) {
            // report the platform's own exception, which Sentry groups better than the wrapper
            val reported = ex.cause ?: ex
            // already linked to another account, or bought while signed in to another one
            val belongsToAnother = ex.code == AccountFunctions.FunctionException.ALREADY_EXISTS ||
                ex.code == AccountFunctions.FunctionException.PERMISSION_DENIED
            _linkState.value = if (belongsToAnother) {
                AppLog.w(TAG, "Couldn't link the ${purchase.store} purchase: ${ex.code}", reported)
                LinkState.BelongsToAnotherAccount
            } else {
                ErrorReports.unexpected(TAG, "Couldn't link the ${purchase.store} purchase: ${ex.code}", reported, "pro.link_purchase", ErrorReports.tags("code" to ex.code))
                attemptedPurchaseTokens.update { it - purchaseToken }
                LinkState.Failed(ex.message)
            }
        } catch (ex: CancellationException) {
            throw ex
        } catch (ex: Exception) {
            ErrorReports.unexpected(TAG, "Couldn't link the ${purchase.store} purchase", ex, "pro.link_purchase")
            attemptedPurchaseTokens.update { it - purchaseToken }
            _linkState.value = LinkState.Failed(ex.message)
        }
    }

    /**
     * Start the store's purchase flow for Pro, tied to the signed in account
     *
     * @param host The screen to show the purchase sheet over
     * @return false if it couldn't start (nobody is signed in, or the store isn't available)
     */
    fun launchPurchase(host: UiHost): Boolean {
        val accountId = obfuscatedAccountId() ?: return false
        return purchases.launchPurchase(host, accountId)
    }

    /**
     * A one-way hash of the signed in account's ID to attach to Play purchases, or null if nobody is
     * signed in. Matches what the backend computes, so it can check who bought a subscription.
     */
    private fun obfuscatedAccountId(): String? {
        val uid = currentUser.value?.uid ?: return null
        return SHA256().digest(uid.encodeToByteArray()).toHexString()
    }

    /**
     * Retry linking this device's purchase after a failure
     */
    fun retryLink() {
        val purchase = purchases.purchase.value ?: return
        if (currentUser.value == null) return
        scope.launch {
            markAttempted(purchase.purchaseToken)
            linkPurchase(purchase)
        }
    }

    /**
     * Sign out of the account on this device. Local favorites and playlists are kept.
     */
    suspend fun signOut() {
        auth.signOut()
        attemptedPurchaseTokens.value = emptySet()
        _linkState.value = LinkState.Idle
        try {
            googleSignIn.clearCredentials()
        } catch (ex: CancellationException) {
            throw ex
        } catch (ex: Exception) {
            AppLog.i(TAG, "Couldn't clear saved credentials", ex)
        }
    }

    /**
     * Permanently delete the account and everything stored for it on the server, then sign out.
     * Local favorites and playlists are kept. The Play subscription has to be cancelled separately.
     * Once started it finishes even if the caller stops waiting (the screen was closed), as the
     * server does, so the app never stays signed in to a deleted account.
     *
     * @return null on success, otherwise an error message
     */
    suspend fun deleteAccount(): String? = scope.async {
        try {
            functions.deleteAccount()
            signOut()
            null
        } catch (ex: CancellationException) {
            throw ex
        } catch (ex: Exception) {
            ErrorReports.unexpected(TAG, "Couldn't delete the account", ex, "account.delete")
            ex.message ?: ex.toString()
        }
    }.await()

    companion object {
        /**
         * The Play Console product ID of the yearly Tabs Lite Pro subscription
         */
        const val PLUS_PRODUCT_ID = "tabslite_plus_yearly"

        /**
         * Where an email sign-in link continues to when it's opened somewhere the app doesn't
         * handle it, such as a computer: the website's sign-in page. Must be on an authorized
         * domain in Firebase Auth.
         *
         * The emailed link itself is on the project's default Firebase Hosting domain
         * (tabslite.firebaseapp.com/__/auth/links), which the manifest's intent filter opens in
         * the app. Don't set ActionCodeSettings' linkDomain to that domain: it's only for custom
         * Hosting domains, and Firebase rejects the default one.
         */
        private const val EMAIL_LINK_CONTINUE_URL = "$TABSLITE_ORIGIN/sign-in/"

        /**
         * How many times listening to the entitlement is started again by itself after it fails,
         * waiting [ENTITLEMENT_RETRY_DELAY] the first time and twice as long each time after; then
         * it's left until the app next comes to the foreground
         */
        private const val ENTITLEMENT_RETRIES = 5
        private val ENTITLEMENT_RETRY_DELAY = 5.seconds
    }
}
