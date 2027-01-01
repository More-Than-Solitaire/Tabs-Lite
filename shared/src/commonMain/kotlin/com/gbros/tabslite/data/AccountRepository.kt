package com.gbros.tabslite.data

import com.gbros.tabslite.ui.common.Message
import com.gbros.tabslite.utilities.AppLog
import com.gbros.tabslite.utilities.ErrorReports
import com.gbros.tabslite.utilities.TAG
import com.gbros.tabslite.utilities.UsageMetrics
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.channels.BufferOverflow
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.takeWhile
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.async
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull
import org.kotlincrypto.hash.sha2.SHA256
import kotlin.coroutines.cancellation.CancellationException
import kotlin.time.Clock
import kotlin.time.Duration.Companion.minutes
import kotlin.time.Duration.Companion.seconds
import kotlin.time.Instant

/**
 * Without [accountsAvailable] the services are the `No*` stand-ins (`NoAccounts.kt`), so nobody is
 * ever signed in or Pro.
 */
class AccountRepository(
    /** Remembers the address a sign-in link was emailed to */
    private val dataAccess: DataAccess,
    /** Runs [start]'s watchers, purchase linking and [deleteAccount] */
    private val scope: CoroutineScope,
    /** Signs in and out, and reports the signed in user */
    private val auth: AccountAuth,
    /** The account picker [signInWithGoogle] gets an ID token from */
    private val googleSignIn: GoogleSignIn,
    /** The passkey prompts, for [signInWithPasskey] and [addPasskey] */
    private val passkeys: Passkeys = NoPasskeys,
    /** Watches the signed in account's entitlement */
    private val entitlements: EntitlementSource,
    /** The backend calls for linking purchases, deleting the account and TV sign-in */
    private val functions: AccountFunctions,
    /** The store's Pro listing and this device's purchase */
    private val purchases: ProPurchases,
    /** Whether this edition has accounts at all ([com.gbros.tabslite.Edition.accountsAvailable]) */
    val accountsAvailable: Boolean = true,
    /** Whether Pro features are shown at all, locked or not ([com.gbros.tabslite.Edition.proAvailable]) */
    val proAvailable: Boolean = accountsAvailable,
    /** The time Pro's end is checked against */
    private val clock: Clock = Clock.System,
    /** [Settings.adminMode], which [isAdmin] needs */
    private val adminMode: Flow<Boolean> = SettingsRepository(dataAccess).observe { it.adminMode },
    /** Waits until [clock] reaches the time given */
    private val waitUntil: suspend (Instant) -> Unit = clock::waitUntil,
    /** What has to be done as the account while it's still signed in, before it signs out; it mustn't take long or throw */
    private val beforeSignOut: suspend () -> Unit = {},
) {
    /** Whether [start] has run */
    private var initialized = false

    /**
     * Purchase updates and the linking work reach it from different threads, so it only changes
     * with atomic updates.
     */
    private val attemptedPurchaseTokens = MutableStateFlow<Set<String>>(emptySet())

    /** Returns false if [token] already was being linked */
    private fun markAttempted(token: String): Boolean {
        while (true) {
            val current = attemptedPurchaseTokens.value
            if (token in current) return false
            if (attemptedPurchaseTokens.compareAndSet(current, current + token)) return true
        }
    }

    /** The Pro entitlement the backend stores for the signed in account */
    data class Entitlement(
        /** The document's top-level `active`; without it the entitlement grants no Pro */
        val active: Boolean,
        /** When the entitlement ends; null grants no Pro */
        val expiresAt: Instant?,
        /** Whether Pro was granted manually with no end date (an active `sources.manual` with `unlimited`) */
        val hasNoEndDate: Boolean = false,
        /** Current or lapsed */
        val hasPlaySubscription: Boolean = false,
        /** The Google Play product subscribed to, current or lapsed, or null if there's none */
        val playProductId: String? = null,
        /** Current or lapsed */
        val hasAppStoreSubscription: Boolean = false,
        /** Whether a store subscription (Play, the App Store or Stripe) may renew it, which earns it [RENEWAL_GRACE] */
        val renews: Boolean = hasPlaySubscription || hasAppStoreSubscription,
        /** When the Pro someone sponsors for everyone ends, or null if the account has none */
        val sponsoredUntil: Instant? = null,
        /** The Pro an admin sponsors for only this account, or null if it has none */
        val accountSponsorship: AccountSponsorship? = null,
        /** Whether this account sponsors Pro for everyone */
        val isSponsor: Boolean = false,
        /** When the account's own Pro ends, from whichever other source lasts longest; null if it has none */
        val ownProUntil: Instant? = null,
        /** Whether any store, grant or sponsor ever gave the account Pro; without one it's there only for [isAdmin] */
        val hasSources: Boolean = true,
        /** Whether the account publishes without review, whether or not it has Pro */
        val isAdmin: Boolean = false,
    ) {
        /**
         * Null if it doesn't grant Pro. A renewing subscription is given [RENEWAL_GRACE] past
         * [expiresAt] for its renewal to arrive, so Pro doesn't go off and back on while it does.
         */
        val proEndsAt: Instant? get() = expiresAt?.takeIf { active }?.let { if (renews) it + RENEWAL_GRACE else it }

        /** Whether this entitlement grants Pro at [now] */
        fun grantsProAt(now: Instant): Boolean = proEndsAt?.let { now < it } ?: false

        /** [accountSponsorship], or null if it has ended by [now] */
        fun accountSponsorshipAt(now: Instant): AccountSponsorship? = accountSponsorship?.takeIf { now < it.until }

        /** Whether the account has Pro at [now] only because someone sponsors it, for everyone or for this account */
        fun isOnlySponsoredAt(now: Instant): Boolean =
            (sponsoredUntil?.let { now < it } == true || accountSponsorshipAt(now) != null) && ownProUntil?.let { now < (if (renews) it + RENEWAL_GRACE else it) } != true

        companion object {
            /** Reads an `entitlements/{uid}` document, with `expiresAt` in epoch milliseconds */
            fun fromDocument(fields: Map<String, Any?>): Entitlement {
                val sources = fields["sources"] as? Map<*, *>
                val manual = sources?.get("manual") as? Map<*, *>
                val sponsor = sources?.get(SPONSOR) as? Map<*, *>
                val accountSponsor = sources?.get(ACCOUNT_SPONSOR) as? Map<*, *>
                return Entitlement(
                    active = fields["active"] as? Boolean ?: false,
                    expiresAt = (fields["expiresAt"] as? Number)?.toLong()?.let(Instant::fromEpochMilliseconds),
                    hasNoEndDate = manual?.get("active") == true && manual["unlimited"] == true,
                    hasPlaySubscription = sources?.containsKey("google_play") == true,
                    playProductId = (sources?.get("google_play") as? Map<*, *>)?.get("productId") as? String,
                    hasAppStoreSubscription = sources?.containsKey("app_store") == true,
                    renews = listOf("google_play", "app_store", "roku", "stripe").any { sources?.containsKey(it) == true },
                    sponsoredUntil = sponsor?.let(::activeUntil),
                    accountSponsorship = accountSponsor?.let(::activeUntil)?.let { until ->
                        (accountSponsor["id"] as? String)?.let { id -> AccountSponsorship(id, accountSponsor["name"] as? String, until) }
                    },
                    isSponsor = sponsor?.get("isSponsor") == true,
                    ownProUntil = sources?.filterKeys { it != SPONSOR && it != ACCOUNT_SPONSOR }?.values?.mapNotNull { (it as? Map<*, *>)?.let(::activeUntil) }?.maxOrNull(),
                    hasSources = !sources.isNullOrEmpty(),
                    isAdmin = fields["admin"] == true,
                )
            }

            /** When one of the document's sources ends, or null if it's inactive */
            private fun activeUntil(source: Map<*, *>): Instant? =
                if (source["active"] == true) (source["expiresAt"] as? Number)?.toLong()?.let(Instant::fromEpochMilliseconds) else null

            /** The source of Pro sponsored for everyone */
            private const val SPONSOR = "sponsor"

            /** The source of Pro sponsored for only this account */
            private const val ACCOUNT_SPONSOR = "account_sponsor"

            /** How long past [expiresAt] a renewing subscription still grants Pro */
            val RENEWAL_GRACE = 10.minutes
        }
    }

    /** Progress of linking this device's store purchase to the signed in account */
    sealed class LinkState {
        /** Nothing is being linked */
        data object Idle : LinkState()
        /** The backend is verifying the purchase */
        data object Linking : LinkState()
        /** The purchase is linked to the signed in account */
        data object Linked : LinkState()
        /** The purchase is already linked to, or was bought from, a different account */
        data object BelongsToAnotherAccount : LinkState()

        /** Retried on the next app start or sign-in */
        data object Failed : LinkState()
    }

    /** Backs [currentUser] */
    private val _currentUser = MutableStateFlow<AccountUser?>(null)

    /** The signed in user, or null if signed out */
    val currentUser: StateFlow<AccountUser?> = _currentUser.asStateFlow()

    /** Backs [signedInUid] */
    private val _signedInUid = MutableStateFlow<String?>(null)

    /** The signed in user's ID, or null if signed out */
    val signedInUid: StateFlow<String?> = _signedInUid.asStateFlow()

    /** Backs [deletingUid] */
    private val _deletingUid = MutableStateFlow<String?>(null)

    /**
     * The account [deleteAccount] is deleting or has deleted, or null. Nothing may be saved to it: the server would keep
     * what arrives after it deleted the rest, with no account left to delete it from.
     */
    val deletingUid: StateFlow<String?> = _deletingUid.asStateFlow()

    /** Backs [entitlement] */
    private val _entitlement = MutableStateFlow<Entitlement?>(null)

    /** Null if there's none or nobody is signed in */
    val entitlement: StateFlow<Entitlement?> = _entitlement.asStateFlow()

    /** Backs [hasAdminRole] */
    private val _hasAdminRole = MutableStateFlow(false)

    /** Whether the signed in account is an admin, so it's offered admin mode, whether or not that's on */
    val hasAdminRole: StateFlow<Boolean> = _hasAdminRole.asStateFlow()

    /** Backs [isAdmin] */
    private val _isAdmin = MutableStateFlow(false)

    /**
     * Whether the signed in account is an admin with admin mode on, so what it submits is published without review and it can
     * open everyone's private and taken-down tabs. The backend checks the role again.
     */
    val isAdmin: StateFlow<Boolean> = _isAdmin.asStateFlow()

    /** Backs [isPlus] */
    private val _isPlus = MutableStateFlow(false)

    /** Whether the signed in account has Pro now; always false without [proAvailable] */
    val isPlus: StateFlow<Boolean> = _isPlus.asStateFlow()

    /** Backs [hasUnavailablePro] */
    private val _hasUnavailablePro = MutableStateFlow(false)

    /** Whether the signed in account has Pro now, but this edition has no Pro features ([proAvailable]) */
    val hasUnavailablePro: StateFlow<Boolean> = _hasUnavailablePro.asStateFlow()

    /** Whether what the signed in account shared can be opened by others: only while it has Pro, in whichever edition */
    val isSharingOn: Flow<Boolean> = combine(isPlus, hasUnavailablePro) { plus, unavailable -> plus || unavailable }.distinctUntilChanged()

    /** Whether the entitlement has loaded or its listen failed; purchases aren't linked until then */
    private val entitlementLoaded = MutableStateFlow(false)

    /** Whether [entitlement] is known for the signed in account, null meaning it has none; a failed listen counts too */
    val isEntitlementLoaded: StateFlow<Boolean> = entitlementLoaded.asStateFlow()

    /** Whether someone is signed in and it's still unknown if they have Pro, so [isPlus] being false means nothing yet */
    val isCheckingPro: Flow<Boolean> = combine(signedInUid, entitlementLoaded) { uid, loaded -> uid != null && !loaded }.distinctUntilChanged()

    /** Backs [proFeatureUses]; dropping one while another is being handled is fine */
    private val _proFeatureUses = MutableSharedFlow<Unit>(extraBufferCapacity = 1, onBufferOverflow = BufferOverflow.DROP_OLDEST)

    /** Each time the user chooses something that needs Pro while they have it, for [SponsorshipRepository]'s notice */
    val proFeatureUses: SharedFlow<Unit> = _proFeatureUses.asSharedFlow()

    /** Records what leads people to Pro and which of its features they use */
    private val proMetrics = ProMetrics(dataAccess, scope, clock) { proSource }

    /** Where the Pro the account has now comes from, for the usage metrics: "bought", "sponsored", "granted" (by hand) or "none" */
    val proSource: String
        get() {
            val now = clock.now()
            val current = _entitlement.value?.takeIf { it.grantsProAt(now) } ?: return "none"
            return if (current.isOnlySponsoredAt(now)) "sponsored" else if (current.renews) "bought" else "granted"
        }

    /** The user chose something that needs Pro. For what goes on while they play (page turns, sync), which a notice would interrupt, call [onProFeatureInUse]. */
    fun onProFeatureUsed(feature: ProFeature) {
        if (!isPlus.value) return
        _proFeatureUses.tryEmit(Unit)
        proMetrics.used(feature)
    }

    /** Something that needs Pro was used, or is in effect, without the user choosing it now: only counts it in the usage metrics */
    fun onProFeatureInUse(feature: ProFeature) {
        if (isPlus.value) proMetrics.used(feature)
    }

    /** The user ran into [feature] without Pro and was told it needs it, for the usage metrics; ignored in an edition that doesn't offer Pro */
    fun onProPromptShown(feature: ProFeature) {
        if (proAvailable && !isPlus.value) proMetrics.promptShown(feature)
    }

    /** The account screen was opened: counts it in the usage metrics if it offers Pro, once it's known whether the account has it */
    suspend fun onAccountScreenShown() {
        if (proAvailable && sellsPro && !awaitSignedInAndPro().second) proMetrics.pageShown()
    }

    /** Whose entitlement is watched: the signed in user's ID, or null */
    private val entitlementUid = MutableStateFlow<String?>(null)

    /** Whether listening to the entitlement failed and hasn't recovered, so [isPlus] may be out of date */
    private val entitlementListenFailed = MutableStateFlow(false)

    /** Raised to start listening to the entitlement again after it failed */
    private val entitlementRestarts = MutableStateFlow(0)

    /** Backs [linkState] */
    private val _linkState = MutableStateFlow<LinkState>(LinkState.Idle)

    /** Progress of linking this device's store purchase to the signed in account */
    val linkState: StateFlow<LinkState> = _linkState.asStateFlow()

    /** Whether this build has a store to sell Pro in; one that doesn't may not point to other ways to pay */
    val sellsPro: Boolean get() = purchases.sellsPro

    /** Whether this device has the store that sells Pro, even if it can't be reached now */
    val isStoreInstalled: Boolean get() = purchases.isStoreInstalled

    /** Null until it loads, or if the store isn't available */
    val plusProduct: StateFlow<ProPurchases.Product?> get() = purchases.product

    /** [ProPurchases.monthlyProduct] */
    val monthlyProduct: StateFlow<ProPurchases.Product?> get() = purchases.monthlyProduct

    /** The completed Pro purchase on this device's store account, or null; [start] links it to the signed in account */
    val purchase: StateFlow<ProPurchases.Purchase?> get() = purchases.purchase

    /** Not set for a cancelled purchase */
    val purchaseFailed: StateFlow<Boolean> get() = purchases.purchaseFailed

    /** Ways to sponsor Pro for everyone that can be bought on this device, with their prices */
    val sponsorProducts: StateFlow<Map<SponsorPlan, ProPurchases.Product>> get() = purchases.sponsorProducts

    /** The completed sponsorship purchase on this device's store account, or null; [SponsorshipRepository] links it */
    val sponsorPurchase: StateFlow<ProPurchases.SponsorPurchase?> get() = purchases.sponsorPurchase

    /** How the last sponsorship purchase went */
    val sponsorPurchaseStatus: StateFlow<ProPurchases.SponsorPurchaseStatus> get() = purchases.sponsorPurchaseStatus

    /** Loads this device's store purchases again */
    suspend fun refreshPurchases() = purchases.refreshPurchases()

    /** Whether [signInWithGoogle] can be used in this build */
    val isGoogleSignInAvailable: Boolean get() = googleSignIn.isAvailable

    /** Whether [signInWithPasskey] and [addPasskey] can be used on this device */
    val arePasskeysAvailable: Boolean get() = passkeys.isAvailable

    /** Safe to call more than once */
    fun start() {
        if (initialized) return
        initialized = true

        purchases.start()

        scope.launch { purchases.results.collect { proMetrics.purchaseFinished(it.plan, it.outcome) } }
        scope.launch { purchases.purchase.collect { if (it != null) proMetrics.purchaseFound() } }

        scope.launch {
            auth.currentUser.collect { user ->
                if (user?.uid != _currentUser.value?.uid) {
                    // forget the previous account's Pro before anyone sees the new account
                    _entitlement.value = null
                    _hasAdminRole.value = false
                    _isAdmin.value = false
                    _isPlus.value = false
                    _hasUnavailablePro.value = false
                    entitlementLoaded.value = false
                    entitlementUid.value = user?.uid
                    entitlementListenFailed.value = false
                }
                _currentUser.value = user
                _signedInUid.value = user?.uid
                // here rather than from [signedInUid], which is null until the session is restored: a crash from the
                // last run is only sent now, with the account Sentry kept from then
                ErrorReports.setAccount(user?.uid)
                // the account screen only asks for a sign-in link's address while signed out
                if (user != null) {
                    dismissPendingEmailLink()
                    forgetEmailedAddress()
                }
            }
        }

        scope.launch {
            combine(_hasAdminRole, adminMode) { hasRole, modeOn -> hasRole && modeOn }.collect { _isAdmin.value = it }
        }

        // A listen that fails is over (Firestore removes the listener), so it's started again a few
        // times with a growing wait, then on the next return to the app (onAppForeground)
        scope.launch {
            combine(entitlementUid, entitlementRestarts) { uid, _ -> uid }.collectLatest { uid ->
                if (uid == null) return@collectLatest
                var failures = 0
                while (true) {
                    var failed = false
                    val startedAt = clock.now()
                    entitlements.observe(uid)
                        .takeWhile { update -> (update !is EntitlementSource.Update.Failed).also { if (!it) failed = true } }
                        .collect { update ->
                            if (entitlementUid.value != uid) return@collect
                            update as EntitlementSource.Update.Loaded
                            entitlementListenFailed.value = false
                            _entitlement.value = update.fields?.let(Entitlement::fromDocument)
                            _hasAdminRole.value = _entitlement.value?.isAdmin == true
                            recheckPro()
                            entitlementLoaded.value = true
                        }
                    if (!failed || entitlementUid.value != uid) return@collectLatest
                    // the last entitlement seen (or none) stands meanwhile
                    entitlementLoaded.value = true
                    entitlementListenFailed.value = true
                    // an update alone doesn't mean the server answered: a listen it refuses first gives the cached entitlement
                    if (clock.now() - startedAt >= ENTITLEMENT_LISTEN_WORKED) failures = 0
                    if (failures >= ENTITLEMENT_RETRIES) return@collectLatest // until onAppForeground
                    delay(ENTITLEMENT_RETRY_DELAY * (1 shl failures))
                    failures++
                }
            }
        }

        // A timer doesn't count time the device spends asleep, so Pro's end is also checked when the
        // app comes back (onAppForeground)
        scope.launch {
            _entitlement.collectLatest { entitlement ->
                val end = entitlement?.proEndsAt ?: return@collectLatest
                waitUntil(end)
                recheckPro()
            }
        }

        // unlike the account, these are on every report
        scope.launch {
            combine(signedInUid, isPlus) { uid, plus -> (uid != null) to plus }
                .distinctUntilChanged()
                .collect { (signedIn, plus) ->
                    ErrorReports.setContextTag("signed_in", signedIn.toString())
                    ErrorReports.setContextTag("pro", plus.toString())
                }
        }

        // covers buying before signing in, signing in later, and app restarts
        scope.launch {
            combine(currentUser, purchases.purchase, isPlus, entitlementLoaded, deletingUid) { user, purchase, plus, loaded, deleting ->
                // deleting an account ends its Pro, which mustn't link the purchase to it again
                if (user != null && user.uid != deleting && purchase != null && !plus && loaded) purchase else null
            }.collect { purchase ->
                // wait for the entitlement to load so already-linked accounts aren't re-linked on every start
                if (purchase != null && markAttempted(purchase.purchaseToken)) {
                    linkPurchase(purchase)
                }
            }
        }
    }

    /** Sets [isPlus], or [hasUnavailablePro] without [proAvailable], to whether the entitlement grants Pro now */
    private fun recheckPro() {
        val hasPro = _entitlement.value?.grantsProAt(clock.now()) ?: false
        _isPlus.value = hasPro && proAvailable
        _hasUnavailablePro.value = hasPro && !proAvailable
    }

    /**
     * Whether someone is signed in, and whether their account has Pro, even in an edition without it. Waits up to
     * [PRO_STATUS_TIMEOUT] for a signed in account's entitlement, and takes it as having no Pro if it doesn't load.
     */
    suspend fun awaitSignedInAndPro(): Pair<Boolean, Boolean> {
        withTimeoutOrNull(PRO_STATUS_TIMEOUT) {
            combine(currentUser, entitlementLoaded) { user, loaded -> user == null || loaded }.first { it }
        }
        return (currentUser.value != null) to (isPlus.value || hasUnavailablePro.value)
    }

    /** [isAdmin], but with admin mode on it waits up to [ADMIN_ROLE_TIMEOUT] for the account to load, as for a link that opens the app */
    suspend fun awaitIsAdmin(): Boolean {
        if (!adminMode.first()) return false
        withTimeoutOrNull(ADMIN_ROLE_TIMEOUT) {
            combine(currentUser, entitlementLoaded) { user, loaded -> user == null || loaded }.first { it }
        }
        return hasAdminRole.value
    }

    /** Pro that ended while the app was away (or the device slept) ends here */
    fun onAppForeground() {
        if (!initialized) return
        recheckPro()
        if (entitlementListenFailed.value) entitlementRestarts.update { it + 1 }
    }

    /** What to tell the user about [ex], or [otherwise] if there's nothing more helpful to say */
    private fun failureMessage(ex: Exception, otherwise: Message): Message = when {
        ErrorReports.isExpected(ex) -> Message.SharingNoInternet
        ex is AccountAuth.LinkUnusableException -> Message.SignInLinkExpired
        ex is AccountAuth.InvalidEmailException -> Message.EmailInvalid
        ex is AccountAuth.TooManyAttemptsException -> Message.TooManyAttempts
        else -> otherwise
    }

    /** Returns null on success or if the user cancelled, otherwise what went wrong */
    suspend fun signInWithGoogle(host: UiHost): Message? {
        if (!googleSignIn.isAvailable) return Message.GoogleSignInUnavailable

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
                    Message.GoogleSignInFailed
                }
                GoogleSignIn.Result.Cancelled -> {
                    UsageMetrics.signInFinished("google", UsageMetrics.Outcome.CANCELLED)
                    null
                }
                GoogleSignIn.Result.NoAccount -> {
                    UsageMetrics.signInFinished("google", UsageMetrics.Outcome.UNAVAILABLE)
                    Message.GoogleSignInNoAccount
                }
            }
        } catch (ex: CancellationException) {
            throw ex
        } catch (ex: Exception) {
            ErrorReports.unexpected(TAG, "Google sign-in failed", ex, "account.sign_in.google")
            UsageMetrics.signInFinished("google", if (ErrorReports.isExpected(ex)) UsageMetrics.Outcome.OFFLINE else UsageMetrics.Outcome.ERROR)
            failureMessage(ex, Message.GoogleSignInFailed)
        }
    }

    /** Returns null on success, otherwise what went wrong */
    suspend fun signInWithApple(idToken: String, rawNonce: String): Message? {
        return try {
            auth.signInWithAppleIdToken(idToken, rawNonce)
            UsageMetrics.signInFinished("apple", UsageMetrics.Outcome.SUCCESS)
            null
        } catch (ex: CancellationException) {
            throw ex
        } catch (ex: Exception) {
            ErrorReports.unexpected(TAG, "Apple sign-in failed", ex, "account.sign_in.apple")
            UsageMetrics.signInFinished("apple", if (ErrorReports.isExpected(ex)) UsageMetrics.Outcome.OFFLINE else UsageMetrics.Outcome.ERROR)
            failureMessage(ex, Message.SignInFailed)
        }
    }

    /** Apple's sheet closed without signing in, with its error [code], or null if the user cancelled. Returns what to say about it, or null. */
    fun onAppleSignInFailed(code: String?): Message? {
        UsageMetrics.signInFinished("apple", if (code == null) UsageMetrics.Outcome.CANCELLED else UsageMetrics.Outcome.ERROR)
        if (code == null) return null
        ErrorReports.problem(TAG, "Sign in with Apple failed ($code)", "account.sign_in.apple.sheet", mapOf("code" to code))
        return Message.SignInFailed
    }

    /** Signs in to the account of the passkey the user picks. Returns null on success or if they cancelled, otherwise what went wrong. */
    suspend fun signInWithPasskey(host: UiHost): Message? = try {
        val outcome = when (val result = passkeys.get(host, functions.startPasskeySignIn())) {
            is Passkeys.Result.Answer -> {
                auth.signInWithCustomToken(functions.finishPasskeySignIn(result.json))
                UsageMetrics.Outcome.SUCCESS
            }
            Passkeys.Result.Cancelled -> UsageMetrics.Outcome.CANCELLED
            Passkeys.Result.NoPasskey, Passkeys.Result.AlreadyAdded, Passkeys.Result.NoScreenLock -> UsageMetrics.Outcome.UNAVAILABLE
        }
        UsageMetrics.signInFinished("passkey", outcome)
        if (outcome == UsageMetrics.Outcome.UNAVAILABLE) Message.PasskeyNotFound else null
    } catch (ex: CancellationException) {
        throw ex
    } catch (ex: Exception) {
        val isRefused = (ex as? AccountFunctions.FunctionException)?.code == AccountFunctions.FunctionException.PERMISSION_DENIED
        if (!isRefused) ErrorReports.unexpected(TAG, "Passkey sign-in failed", ex, "account.sign_in.passkey")
        UsageMetrics.signInFinished(
            "passkey",
            when {
                isRefused -> UsageMetrics.Outcome.UNAVAILABLE
                ErrorReports.isExpected(ex) -> UsageMetrics.Outcome.OFFLINE
                else -> UsageMetrics.Outcome.ERROR
            },
        )
        if (isRefused) Message.PasskeyNotWorking else Message.PasskeyFailed
    }

    /** The outcome of [addPasskey] */
    sealed interface AddPasskeyResult {
        /** The signed in account now has [passkey] too */
        data class Added(val passkey: Passkey) : AddPasskeyResult
        /** The user closed the prompt */
        data object Cancelled : AddPasskeyResult
        /** It wasn't added because of [error] */
        data class Failed(val error: Message) : AddPasskeyResult
    }

    /** Makes a passkey on this device that signs in to the signed in account, which must have signed in minutes ago */
    suspend fun addPasskey(host: UiHost): AddPasskeyResult = try {
        when (val result = passkeys.create(host, functions.startPasskeyRegistration())) {
            is Passkeys.Result.Answer -> AddPasskeyResult.Added(functions.finishPasskeyRegistration(result.json, passkeys.deviceName))
            Passkeys.Result.Cancelled -> AddPasskeyResult.Cancelled
            Passkeys.Result.AlreadyAdded -> AddPasskeyResult.Failed(Message.PasskeyAlreadyAdded)
            Passkeys.Result.NoScreenLock -> AddPasskeyResult.Failed(Message.PasskeyNeedsScreenLock)
            Passkeys.Result.NoPasskey -> AddPasskeyResult.Failed(Message.PasskeyFailed)
        }
    } catch (ex: CancellationException) {
        throw ex
    } catch (ex: Exception) {
        val message = when ((ex as? AccountFunctions.FunctionException)?.code) {
            AccountFunctions.FunctionException.FAILED_PRECONDITION -> Message.PasskeySignInAgain
            AccountFunctions.FunctionException.RESOURCE_EXHAUSTED -> Message.PasskeyTooMany
            else -> Message.PasskeyFailed.also { ErrorReports.unexpected(TAG, "Couldn't add a passkey", ex, "account.passkey.add") }
        }
        AddPasskeyResult.Failed(message)
    }

    /** The signed in account's passkeys, oldest first, or null if they couldn't be loaded */
    suspend fun loadPasskeys(): List<Passkey>? = try {
        functions.listPasskeys()
    } catch (ex: CancellationException) {
        throw ex
    } catch (ex: Exception) {
        ErrorReports.unexpected(TAG, "Couldn't load the passkeys", ex, "account.passkey.list")
        null
    }

    /** Stops the passkey [id] from signing in to the signed in account. Returns null on success, otherwise what went wrong. */
    suspend fun removePasskey(id: String): Message? = try {
        functions.deletePasskey(id)
        null
    } catch (ex: CancellationException) {
        throw ex
    } catch (ex: Exception) {
        ErrorReports.unexpected(TAG, "Couldn't remove a passkey", ex, "account.passkey.remove")
        Message.PasskeyFailed
    }

    /** Returns null on success, otherwise what went wrong */
    suspend fun sendEmailSignInLink(email: String): Message? {
        return try {
            auth.sendSignInLinkToEmail(email.trim(), EMAIL_LINK_CONTINUE_URL)
            // remember the address so the link can complete sign-in when it opens the app
            dataAccess.upsert(Preference(Preference.PENDING_SIGN_IN_EMAIL, email.trim()))
            null
        } catch (ex: CancellationException) {
            throw ex
        } catch (ex: Exception) {
            AppLog.w(TAG, "Couldn't send the sign-in email", ex)
            failureMessage(ex, Message.SignInEmailFailed)
        }
    }

    /** Whether [link] (null for none) is an email sign-in link */
    fun isEmailSignInLink(link: String?): Boolean = link != null && auth.isSignInWithEmailLink(link)

    /** The outcome of [completeEmailSignIn] */
    sealed class EmailLinkResult {
        /** Signed in with the link */
        data object SignedIn : EmailLinkResult()

        /** The link waits in [pendingEmailLink] until the user enters their address */
        data object NeedsEmail : EmailLinkResult()
        /** Sign-in failed because of [error] */
        data class Failed(val error: Message) : EmailLinkResult()
    }

    /** Backs [pendingEmailLink] */
    private val _pendingEmailLink = MutableStateFlow<String?>(null)

    /** Waiting for the user to confirm their address ([completeEmailSignInWithAddress]) */
    val pendingEmailLink: StateFlow<String?> = _pendingEmailLink.asStateFlow()

    /** Backs [emailLinkNeedsAccountScreen] */
    private val _emailLinkNeedsAccountScreen = MutableStateFlow(false)

    /**
     * Set once per link: the navigation calls [accountScreenOpenedForEmailLink] once it has opened
     * the screen, so recreating the activity doesn't open it again.
     */
    val emailLinkNeedsAccountScreen: StateFlow<Boolean> = _emailLinkNeedsAccountScreen.asStateFlow()

    /** Clears [emailLinkNeedsAccountScreen] once the account screen has opened for [pendingEmailLink] */
    fun accountScreenOpenedForEmailLink() {
        _emailLinkNeedsAccountScreen.value = false
    }

    /** Forgets [pendingEmailLink] and clears [emailLinkNeedsAccountScreen] */
    fun dismissPendingEmailLink() {
        _pendingEmailLink.value = null
        _emailLinkNeedsAccountScreen.value = false
    }

    /**
     * If the link wasn't requested on this device, or the remembered address isn't the one it was
     * sent to, the link waits in [pendingEmailLink] for the user to enter their address.
     */
    suspend fun completeEmailSignIn(link: String): EmailLinkResult {
        val email = dataAccess.getPreferenceValue(Preference.PENDING_SIGN_IN_EMAIL)
        if (email.isNullOrBlank()) return askForAddress(link)
        val failure = signInWithEmailLink(email, link) ?: return EmailLinkResult.SignedIn
        if (!failure.mayBeWrongAddress) return EmailLinkResult.Failed(failure.error)
        forgetEmailedAddress()
        return askForAddress(link)
    }

    /** Keeps [link] in [pendingEmailLink] for the account screen, unless someone is already signed in */
    private fun askForAddress(link: String): EmailLinkResult {
        // the account screen only asks for an address while signed out
        if (auth.currentUser.value != null) {
            return EmailLinkResult.Failed(Message.AlreadySignedIn)
        }
        _pendingEmailLink.value = link
        _emailLinkNeedsAccountScreen.value = true
        return EmailLinkResult.NeedsEmail
    }

    /** Forgets the remembered address a sign-in link was emailed to */
    private suspend fun forgetEmailedAddress() {
        if (!dataAccess.getPreferenceValue(Preference.PENDING_SIGN_IN_EMAIL).isNullOrBlank()) {
            dataAccess.upsert(Preference(Preference.PENDING_SIGN_IN_EMAIL, ""))
        }
    }

    /** Returns null on success, otherwise what went wrong */
    suspend fun completeEmailSignInWithAddress(email: String): Message? {
        val link = _pendingEmailLink.value ?: return Message.SignInLinkUsed
        return signInWithEmailLink(email.trim(), link)?.error
    }

    /** @property mayBeWrongAddress Whether the link might work with another address */
    private class EmailLinkFailure(val error: Message, val mayBeWrongAddress: Boolean)

    /** Signs in with [link] as [email]; returns null on success, otherwise why it failed */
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
            EmailLinkFailure(if (ex is AccountAuth.InvalidEmailException) Message.SignInLinkOtherAddress else failureMessage(ex, Message.SignInFailed), mayBeWrongAddress = !offline && ex !is AccountAuth.LinkUnusableException && ex !is AccountAuth.TooManyAttemptsException)
        }
    }

    /** Collect it while the code is on screen */
    fun tvSignIn(): Flow<TvSignInState> = tvSignIn(functions, auth)

    /** Signs the TV showing [code] in to this account and returns the outcome */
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

    /** Asks the backend to verify [purchase] and grant Pro to the signed in account, updating [linkState] */
    private suspend fun linkPurchase(purchase: ProPurchases.Purchase) {
        val purchaseToken = purchase.purchaseToken
        _linkState.value = LinkState.Linking
        try {
            when (purchase.store) {
                ProPurchases.Store.GooglePlay -> functions.linkPlayPurchase(purchaseToken, purchase.plan.playProductId)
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
                LinkState.Failed
            }
        } catch (ex: CancellationException) {
            throw ex
        } catch (ex: Exception) {
            ErrorReports.unexpected(TAG, "Couldn't link the ${purchase.store} purchase", ex, "pro.link_purchase")
            attemptedPurchaseTokens.update { it - purchaseToken }
            _linkState.value = LinkState.Failed
        }
    }

    /** Returns false if it couldn't start (nobody is signed in, or the store isn't available or doesn't sell [plan]) */
    fun launchPurchase(host: UiHost, plan: ProPlan): Boolean {
        val accountId = obfuscatedAccountId() ?: return false
        return purchases.launchPurchase(host, accountId, plan).also { if (it) proMetrics.checkoutStarted() }
    }

    /** Returns false if it couldn't start (nobody is signed in, or the store doesn't sell [plan]) */
    fun launchSponsorPurchase(host: UiHost, plan: SponsorPlan): Boolean {
        val accountId = obfuscatedAccountId() ?: return false
        return purchases.launchSponsorPurchase(host, plan, accountId)
    }

    /** Matches what the backend computes, so it can check who bought a subscription */
    private fun obfuscatedAccountId(): String? {
        val uid = currentUser.value?.uid ?: return null
        return SHA256().digest(uid.encodeToByteArray()).toHexString()
    }

    /** Asks the store again for a Pro purchase, and links it to the signed in account if it hasn't been */
    suspend fun restorePurchases(): StoreRestoreResult {
        val known = purchases.purchase.value
        val result = purchases.restore()
        // [start] links a purchase it hadn't seen; one it couldn't link before needs another try
        if (known != null && purchases.purchase.value == known && !isPlus.value) retryLink()
        return result
    }

    /** Links this device's purchase again, if there is one and someone is signed in */
    fun retryLink() {
        val purchase = purchases.purchase.value ?: return
        if (currentUser.value == null) return
        scope.launch {
            markAttempted(purchase.purchaseToken)
            linkPurchase(purchase)
        }
    }

    /** Local favorites and playlists are kept */
    suspend fun signOut() {
        beforeSignOut()
        endSession()
    }

    /** Signs out on this device, without telling the backend */
    private suspend fun endSession() {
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
     * Finishes even if the caller stops waiting, so the app never stays signed in to a deleted
     * account. The user's private tabs stay on this device. Returns null on success, otherwise what went wrong.
     */
    suspend fun deleteAccount(): Message? = scope.async {
        try {
            val uid = signedInUid.value
            _deletingUid.value = uid
            try {
                functions.deleteAccount()
            } catch (ex: Exception) {
                _deletingUid.value = null
                throw ex
            }
            // before signing out: opened without the account, they'd look like tabs that stopped being shared, whose content is forgotten
            if (uid != null) keepPrivateTabs(uid)
            endSession()
            null
        } catch (ex: CancellationException) {
            throw ex
        } catch (ex: Exception) {
            ErrorReports.unexpected(TAG, "Couldn't delete the account", ex, "account.delete")
            failureMessage(ex, Message.AccountDeleteFailed)
        }
    }.await()

    /** Keeps this device's copies of the private tabs of the deleted account [uid]; if that fails it's reported, as the account is gone either way */
    private suspend fun keepPrivateTabs(uid: String) {
        try {
            dataAccess.keepPrivateTabsOf(uid)
        } catch (ex: CancellationException) {
            throw ex
        } catch (ex: Exception) {
            ErrorReports.unexpected(TAG, "Couldn't keep the private tabs of a deleted account", ex, "account.keep_private_tabs")
        }
    }

    companion object {
        /** Must be on an authorized domain in Firebase Auth */
        private const val EMAIL_LINK_CONTINUE_URL = "$TABSLITE_ORIGIN/sign-in/"

        /** The longest [awaitSignedInAndPro] waits for the entitlement */
        private val PRO_STATUS_TIMEOUT = 30.seconds
        /** The longest [awaitIsAdmin] waits for the entitlement, while the user waits for a tab */
        private val ADMIN_ROLE_TIMEOUT = 5.seconds
        /** How many times the entitlement listen restarts by itself after failing, before waiting for [onAppForeground] */
        private const val ENTITLEMENT_RETRIES = 5
        /** The wait before restarting a failed entitlement listen, doubled after each failure */
        private val ENTITLEMENT_RETRY_DELAY = 5.seconds

        /** How long an entitlement listen has to last to count as having worked, so its failure starts the retries over */
        private val ENTITLEMENT_LISTEN_WORKED = 1.minutes
    }
}

/** Suspends until this clock reaches [time], going by how long that is now */
internal suspend fun Clock.waitUntil(time: Instant) {
    val wait = time - now()
    if (wait.isPositive()) delay(wait)
}
