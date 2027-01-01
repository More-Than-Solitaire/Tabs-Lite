package com.gbros.tabslite.ui.account

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.gbros.tabslite.data.AccountRepository
import com.gbros.tabslite.data.AccountUser
import com.gbros.tabslite.data.Passkey
import com.gbros.tabslite.data.ProPlan
import com.gbros.tabslite.data.ProPurchases
import com.gbros.tabslite.data.Sponsorship
import com.gbros.tabslite.data.SponsorshipRepository
import com.gbros.tabslite.data.StoreRestoreResult
import com.gbros.tabslite.data.TvSignInState
import com.gbros.tabslite.data.UiHost
import com.gbros.tabslite.data.shownEnd
import com.gbros.tabslite.ui.common.Message
import com.gbros.tabslite.ui.common.UserMessage
import com.gbros.tabslite.ui.common.launchFeedback
import com.gbros.tabslite.utilities.FeedbackSender
import com.gbros.tabslite.utilities.Screenshot
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.IO
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlin.time.Clock
import kotlin.time.Instant

/** What the account screen shows: signing in, Tabs Lite Pro and buying it */
data class AccountUiState(
    /** The signed in account's email address, or null if nobody is signed in or it has none */
    val signedInEmail: String? = null,
    /** Whether someone is signed in */
    val isSignedIn: Boolean = false,
    /** Whether the signed in account has Pro now */
    val isPlus: Boolean = false,
    /** Whether this edition has Pro; without it the screen is only about the account */
    val proAvailable: Boolean = true,
    /** Whether the account has Pro that this edition can't use, which the screen says */
    val hasUnavailablePro: Boolean = false,
    /** When the account's Pro entitlement expires, or null if it has none or no expiry */
    val plusExpiresAt: Instant? = null,
    /** Whether Pro was granted by hand with no end date, so there's no expiry to show */
    val plusHasNoEndDate: Boolean = false,
    /** Whether the account has a Google Play subscription, current or lapsed */
    val hasPlaySubscription: Boolean = false,
    /** The Google Play product to manage: the account's subscription, or one on this device it isn't linked to yet */
    val playProductId: String = ProPlan.Yearly.playProductId,
    /** Whether the account has an App Store subscription, current or lapsed */
    val hasAppStoreSubscription: Boolean = false,

    /**
     * When the Pro someone sponsors ends, for a user who has it from them or would by signing in; null for someone with
     * their own Pro, and while nobody sponsors it
     */
    val proSponsoredUntil: Instant? = null,
    /** The approved names of who sponsors it, with [proSponsoredUntil]; may be empty */
    val proSponsors: List<String> = emptyList(),
    /** Whether it's sponsored for only this account, rather than for everyone */
    val isProSponsoredForAccount: Boolean = false,
    /** Whether the account can sponsor Pro for everyone on this device, or already does */
    val canSponsorPro: Boolean = false,

    /** What Pro costs a year; null if that can't be bought in the app now */
    val plusPrice: String? = null,
    /** What Pro costs a month; null if that can't be bought in the app now */
    val plusMonthlyPrice: String? = null,
    /** Whether to offer buying Pro on the website: only on a device without the store, as Google Play doesn't allow the link otherwise */
    val offersWebPurchase: Boolean = false,
    /** Whether this build can't sell Pro, or point to where it's sold, though an account that has it can use it here */
    val proNotSoldHere: Boolean = false,
    /** Whether the last Pro purchase failed or couldn't be started (not set for a cancelled one) */
    val purchaseFailed: Boolean = false,
    /** Whether the store has a Pro purchase on this device while the account doesn't have Pro */
    val hasUnlinkedPurchase: Boolean = false,
    /** Whether the user asked to restore purchases and the store has none */
    val nothingToRestore: Boolean = false,
    /** Progress of linking this device's purchase to the signed in account */
    val linkState: AccountRepository.LinkState = AccountRepository.LinkState.Idle,
    /** The address this screen last emailed a sign-in link to, or null if none was sent or the user signed out since */
    val emailLinkSentTo: String? = null,

    /**
     * A sign-in link opened the app on a device that didn't request it, so the user needs to enter
     * their email address to finish signing in
     */
    val needsEmailToFinishSignIn: Boolean = false,
    /** Whether passkeys can be used on this device, to sign in or for the account */
    val arePasskeysAvailable: Boolean = false,
    /** The signed in account's passkeys, oldest first, or null while they aren't loaded */
    val passkeys: List<Passkey>? = null,
    /** Whether [passkeys] couldn't be loaded */
    val passkeysFailed: Boolean = false,
    /** Whether the user signed in with this screen's own buttons, rather than with an emailed link, which says so itself */
    val signedInHere: Boolean = false,
    /** Whether an account action (signing in or out, sending a sign-in link, deleting the account) is running */
    val isBusy: Boolean = false,
    /** The last error, or null */
    val error: Message? = null,
    /** Whether feedback was sent, or null; the screen calls [AccountViewModel.onUserMessageShown] once it has shown it */
    val userMessage: UserMessage? = null,
)

/** The account screen: signing in and out, buying Pro, deleting the account, and signing in on a TV */
class AccountViewModel(
    /** The signed in account, and buying Pro */
    private val account: AccountRepository,
    /** Who sponsors Pro for everyone */
    private val sponsorships: SponsorshipRepository,
    /** Sends what the user writes to priority support */
    private val feedback: FeedbackSender,
    /** The time a sponsorship's end is checked against */
    private val clock: Clock = Clock.System,
    /** Where feedback is sent, which blocks */
    private val ioDispatcher: CoroutineDispatcher = Dispatchers.IO,
) : ViewModel() {

    /** What this screen keeps track of itself, rather than reading from the account */
    private data class Progress(
        /** The trimmed address a sign-in link was last emailed to, or null */
        val emailLinkSentTo: String? = null,
        /** Whether a [runBusy] action is running */
        val isBusy: Boolean = false,
        /** The error from the last action, or null */
        val error: Message? = null,
        /** Whether the last purchase couldn't be started (nobody signed in, or the store refused) */
        val purchaseLaunchFailed: Boolean = false,
        /** Whether the last restore found no purchase */
        val nothingToRestore: Boolean = false,
        /** Whether the last action was signing in and didn't fail; the user may have cancelled it */
        val finishedSigningIn: Boolean = false,
        /** [AccountUiState.passkeys] */
        val passkeys: List<Passkey>? = null,
        /** [AccountUiState.passkeysFailed] */
        val passkeysFailed: Boolean = false,
        /** [AccountUiState.userMessage] */
        val userMessage: UserMessage? = null,
    )

    /** Whether this edition has Pro */
    private val proAvailable = account.proAvailable

    /** Whether Pro has to be bought on the website, for want of a store on this device */
    private val offersWebPurchase = proAvailable && account.sellsPro && !account.isStoreInstalled

    /** Whether this edition has Pro but this build can't sell it */
    private val proNotSoldHere = proAvailable && !account.sellsPro

    /** This screen's own [Progress] */
    private val progress = MutableStateFlow(Progress())

    /** The account as the screen shows it, apart from this screen's own [Progress] */
    private data class Account(
        /** The signed in user, or null */
        val user: AccountUser?,
        /** The account's Pro entitlement, or null if there's none or nobody is signed in */
        val entitlement: AccountRepository.Entitlement?,
        /** Whether the account has Pro now */
        val isPlus: Boolean,
        /** Whether the account has Pro that this edition can't use */
        val hasUnavailablePro: Boolean,
        /** Pro as the store sells it, or null until it loads or if the store isn't available */
        val product: ProPurchases.Product?,
        /** As [product], paid monthly */
        val monthlyProduct: ProPurchases.Product?,
        /** The store's Pro purchase on this device, or null */
        val purchase: ProPurchases.Purchase?,
        /** Whether the last purchase failed (not set for a cancelled one) */
        val purchaseFailed: Boolean,
        /** Progress of linking [purchase] to the account */
        val linkState: AccountRepository.LinkState,
        /** A sign-in link waiting for the user to enter their address, or null */
        val pendingEmailLink: String?,
        /** Who sponsors Pro for everyone now */
        val sponsors: List<Sponsorship>,
        /** Whether the store sells sponsorships */
        val sellsSponsorships: Boolean,
    )

    /** [Account], updated whenever any of the account's flows changes */
    private val accountState = combine(
        combine(account.currentUser, account.entitlement, account.isPlus, ::Triple),
        combine(account.plusProduct, account.purchase, account.purchaseFailed, ::Triple),
        combine(account.linkState, account.pendingEmailLink, account.hasUnavailablePro, ::Triple),
        combine(sponsorships.active, account.sponsorProducts, account.monthlyProduct, ::Triple),
    ) { (user, entitlement, isPlus), (product, purchase, purchaseFailed), (linkState, pendingEmailLink, hasUnavailablePro), (sponsors, sponsorProducts, monthlyProduct) ->
        Account(user, entitlement, isPlus, hasUnavailablePro, product, monthlyProduct, purchase, purchaseFailed, linkState, pendingEmailLink, sponsors, sponsorProducts.isNotEmpty())
    }

    /**
     * The account's flows all hold a value already, so the screen starts from them, and a signed in
     * user never sees the signed out screen first
     */
    private fun currentAccount() = Account(
        user = account.currentUser.value,
        entitlement = account.entitlement.value,
        isPlus = account.isPlus.value,
        hasUnavailablePro = account.hasUnavailablePro.value,
        product = account.plusProduct.value,
        monthlyProduct = account.monthlyProduct.value,
        purchase = account.purchase.value,
        purchaseFailed = account.purchaseFailed.value,
        linkState = account.linkState.value,
        pendingEmailLink = account.pendingEmailLink.value,
        sponsors = sponsorships.active.value,
        sellsSponsorships = account.sponsorProducts.value.isNotEmpty(),
    )

    /** What the screen shows */
    val state: StateFlow<AccountUiState> = combine(accountState, progress, ::uiState)
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), uiState(currentAccount(), progress.value))

    init {
        viewModelScope.launch { sponsorships.refresh() }
        viewModelScope.launch { account.onAccountScreenShown() }
        if (account.arePasskeysAvailable) {
            viewModelScope.launch {
                account.signedInUid.collectLatest { uid ->
                    // never one account's under another
                    progress.update { it.copy(passkeys = null, passkeysFailed = false) }
                    if (uid != null) loadPasskeys()
                }
            }
        }
    }

    /** Loads the signed in account's passkeys into [progress] */
    private suspend fun loadPasskeys() {
        val loaded = account.loadPasskeys()
        progress.update { it.copy(passkeys = loaded, passkeysFailed = loaded == null) }
    }

    /** The sponsored Pro that [AccountUiState] shows */
    private data class SponsoredPro(
        /** [AccountUiState.proSponsoredUntil] */
        val until: Instant,
        /** [AccountUiState.proSponsors] */
        val names: List<String>,
        /** [AccountUiState.isProSponsoredForAccount] */
        val isForAccount: Boolean = false,
    )

    /** The sponsored Pro to show, whichever ends last, or null for none */
    private fun sponsoredPro(account: Account): SponsoredPro? {
        val now = clock.now()
        val active = account.sponsors.filter { it.proUntil > now }
        val names = active.mapNotNull { it.name }
        val shown = active.maxOfOrNull { it.shownEnd(now) }
        if (account.user == null) return shown?.let { SponsoredPro(it, names) }
        // the entitlement says so even if who sponsors it couldn't be loaded
        val entitlement = account.entitlement?.takeIf { account.isPlus && it.isOnlySponsoredAt(now) } ?: return null
        val forEveryone = (shown ?: entitlement.sponsoredUntil)?.let { SponsoredPro(it, names) }
        val forAccount = entitlement.accountSponsorshipAt(now)?.let { SponsoredPro(it.until, listOfNotNull(it.name), isForAccount = true) }
        return listOfNotNull(forAccount, forEveryone).maxByOrNull { it.until }
    }

    /** The screen's state from the account and this screen's [Progress] */
    private fun uiState(account: Account, progress: Progress): AccountUiState {
        val sponsored = sponsoredPro(account)
        return AccountUiState(
            signedInEmail = account.user?.email,
            isSignedIn = account.user != null,
            isPlus = account.isPlus,
            proAvailable = proAvailable,
            // Pro sponsored for everyone isn't theirs, so there's nothing of theirs that doesn't work here
            hasUnavailablePro = account.hasUnavailablePro && account.entitlement?.let { it.isOnlySponsoredAt(clock.now()) && it.accountSponsorshipAt(clock.now()) == null } != true,
            plusExpiresAt = account.entitlement?.expiresAt,
            plusHasNoEndDate = account.entitlement?.hasNoEndDate ?: false,
            hasPlaySubscription = account.entitlement?.hasPlaySubscription ?: false,
            playProductId = account.entitlement?.playProductId ?: (account.purchase?.plan ?: ProPlan.Yearly).playProductId,
            hasAppStoreSubscription = account.entitlement?.hasAppStoreSubscription ?: false,
            proSponsoredUntil = sponsored?.until,
            proSponsors = sponsored?.names.orEmpty(),
            isProSponsoredForAccount = sponsored?.isForAccount == true,
            canSponsorPro = account.user != null && (account.sellsSponsorships || account.entitlement?.isSponsor == true),
            plusPrice = account.product?.formattedPrice,
            plusMonthlyPrice = account.monthlyProduct?.formattedPrice,
            offersWebPurchase = offersWebPurchase,
            proNotSoldHere = proNotSoldHere,
            purchaseFailed = account.purchaseFailed || progress.purchaseLaunchFailed,
            hasUnlinkedPurchase = account.purchase != null && !account.isPlus,
            nothingToRestore = progress.nothingToRestore,
            linkState = account.linkState,
            needsEmailToFinishSignIn = account.pendingEmailLink != null,
            emailLinkSentTo = progress.emailLinkSentTo,
            arePasskeysAvailable = this.account.arePasskeysAvailable,
            passkeys = progress.passkeys,
            passkeysFailed = progress.passkeysFailed,
            signedInHere = account.user != null && progress.finishedSigningIn,
            isBusy = progress.isBusy,
            error = progress.error,
            userMessage = progress.userMessage,
        )
    }

    /** How many times the user asked for a new TV sign-in code; each change restarts [tvSignIn] */
    private val tvCodesRequested = MutableStateFlow(0)

    /** Only while a TV's screen shows it, so nothing is asked of the backend otherwise */
    @OptIn(ExperimentalCoroutinesApi::class)
    val tvSignIn: StateFlow<TvSignInState> = tvCodesRequested.flatMapLatest { account.tvSignIn() }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(), TvSignInState.Starting)

    /** Starts signing in on a TV over, with a new code */
    fun onNewTvCode() = tvCodesRequested.update { it + 1 }

    /** Only offered once signed in, so the purchase is tied to the account from the start. */
    fun subscribe(host: UiHost, plan: ProPlan) {
        val started = account.launchPurchase(host, plan)
        progress.update {
            it.copy(error = if (started) null else Message.StorePurchaseFailed, purchaseLaunchFailed = !started)
        }
    }

    /** Finds a Pro subscription bought earlier with this device's store account */
    fun restorePurchases() = runBusy {
        when (account.restorePurchases()) {
            StoreRestoreResult.Done -> {
                if (account.purchase.value == null) progress.update { it.copy(nothingToRestore = true) }
                null
            }
            StoreRestoreResult.Cancelled -> null
            StoreRestoreResult.Failed -> Message.StoreUnreachable
        }
    }

    /** Signs in with Google, showing progress and then any error */
    fun signInWithGoogle(host: UiHost) = runSignIn {
        account.signInWithGoogle(host)
    }

    /** Signs in with a passkey the user picks, showing progress and then any error */
    fun signInWithPasskey(host: UiHost) = runSignIn {
        account.signInWithPasskey(host)
    }

    /** Adds a passkey of this device to the signed in account */
    fun addPasskey(host: UiHost) = runBusy {
        when (val result = account.addPasskey(host)) {
            is AccountRepository.AddPasskeyResult.Added -> {
                // if the others didn't load, showing only this one would hide them
                if (progress.value.passkeys == null) loadPasskeys() else progress.update { it.copy(passkeys = it.passkeys.orEmpty() + result.passkey) }
                null
            }
            AccountRepository.AddPasskeyResult.Cancelled -> null
            is AccountRepository.AddPasskeyResult.Failed -> result.error
        }
    }

    /** Removes the passkey [id] from the signed in account */
    fun removePasskey(id: String) = runBusy {
        val error = account.removePasskey(id)
        if (error == null) progress.update { state -> state.copy(passkeys = state.passkeys?.filter { it.id != id }) }
        error
    }

    /** Signs in with the ID token and raw nonce from Sign in with Apple */
    fun signInWithApple(idToken: String, rawNonce: String) = runSignIn {
        account.signInWithApple(idToken, rawNonce)
    }

    /** Apple's sheet closed without signing in, with its error [code], or null if the user cancelled */
    fun onAppleSignInFailed(code: String?) = runSignIn { account.onAppleSignInFailed(code) }

    /** Emails a sign-in link to [email], and records the address if it was sent */
    fun sendEmailLink(email: String) = runBusy {
        val error = account.sendEmailSignInLink(email)
        if (error == null) progress.update { it.copy(emailLinkSentTo = email.trim()) }
        error
    }

    /** Finishes signing in with the pending sign-in link and the address the user entered */
    fun finishEmailSignIn(email: String) = runSignIn {
        account.completeEmailSignInWithAddress(email)
    }

    /** Tries again to link this device's purchase to the signed in account */
    fun retryLink() {
        account.retryLink()
    }

    /** Signs out and forgets the address a sign-in link was sent to */
    fun signOut() = runBusy {
        account.signOut()
        progress.update { it.copy(emailLinkSentTo = null) }
        null
    }

    /** Deletes the signed in account, showing progress and then any error */
    fun deleteAccount() = runBusy {
        account.deleteAccount()
    }

    /** Sends what the user wrote to priority support, with [screenshot] if given; does nothing if [message] is blank */
    fun sendFeedback(message: String, email: String?, screenshot: Screenshot?) =
        viewModelScope.launchFeedback(feedback, account, ioDispatcher, message, email, screenshot) { progress.update { state -> state.copy(userMessage = it) } }

    /** Clears [AccountUiState.userMessage] */
    fun onUserMessageShown() = progress.update { it.copy(userMessage = null) }

    /** Clears [AccountUiState.error] and [AccountUiState.nothingToRestore] */
    fun dismissError() {
        progress.update { it.copy(error = null, nothingToRestore = false) }
    }

    /**
     * Leaving the account screen dismisses a sign-in link still waiting for its address, so the
     * screen isn't opened for it again
     */
    override fun onCleared() {
        account.dismissPendingEmailLink()
    }

    /** [runBusy] for an [action] that signs in, for [AccountUiState.signedInHere] */
    private fun runSignIn(action: suspend () -> Message?) = runBusy {
        action().also { error -> progress.update { it.copy(finishedSigningIn = error == null) } }
    }

    /** [action] returns what went wrong, or null on success */
    private fun runBusy(action: suspend () -> Message?) {
        if (progress.value.isBusy) return
        progress.update { it.copy(isBusy = true, error = null, finishedSigningIn = false) }
        viewModelScope.launch {
            var error: Message? = null
            try {
                error = action()
            } finally {
                progress.update { it.copy(isBusy = false, error = error) }
            }
        }
    }
}
