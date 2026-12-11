package com.gbros.tabslite.ui.account

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.gbros.tabslite.data.AccountRepository
import com.gbros.tabslite.data.UiHost
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlin.time.Instant

/**
 * What the Tabs Lite Pro account screen shows
 */
data class AccountUiState(
    /**
     * The signed in account's email address, or null if nobody is signed in
     */
    val signedInEmail: String? = null,

    val isSignedIn: Boolean = false,

    /**
     * Whether the signed in account has an active Pro subscription
     */
    val isPlus: Boolean = false,

    /**
     * When the current Pro subscription period ends
     */
    val plusExpiresAt: Instant? = null,

    /**
     * Whether Pro was granted with no end date, so there's no expiry to show
     */
    val plusHasNoEndDate: Boolean = false,

    /**
     * Whether the account has a Google Play subscription to manage
     */
    val hasPlaySubscription: Boolean = false,

    /**
     * Whether the account has an App Store subscription the App Store can manage (iOS)
     */
    val hasAppStoreSubscription: Boolean = false,

    /**
     * The localized yearly price of Pro, or null if Pro can't be bought on this device
     */
    val plusPrice: String? = null,

    /**
     * Whether buying Pro through Google Play just failed, so the screen points to buying it on the
     * website instead
     */
    val purchaseFailed: Boolean = false,

    /**
     * Whether this device bought Pro but it hasn't been linked to an account yet
     */
    val hasUnlinkedPurchase: Boolean = false,

    /**
     * Progress of linking this device's purchase to the signed in account
     */
    val linkState: AccountRepository.LinkState = AccountRepository.LinkState.Idle,

    /**
     * The address a sign-in link was just emailed to, or null if none was sent
     */
    val emailLinkSentTo: String? = null,

    /**
     * Whether a sign-in link opened the app on a device that didn't request it, so the user needs
     * to enter their email address to finish signing in
     */
    val needsEmailToFinishSignIn: Boolean = false,

    /**
     * Whether a sign-in, sign-out or account deletion is in progress
     */
    val isBusy: Boolean = false,

    /**
     * The last error to show, or null
     */
    val errorMessage: String? = null,
)

/**
 * Tabs Lite Pro: buying it, signing in, and managing the account
 */
class AccountViewModel(private val account: AccountRepository) : ViewModel() {

    /**
     * What this screen keeps track of itself, rather than reading from the account
     */
    private data class Progress(
        val emailLinkSentTo: String? = null,
        val isBusy: Boolean = false,
        val errorMessage: String? = null,
        val purchaseLaunchFailed: Boolean = false,
    )

    private val progress = MutableStateFlow(Progress())

    private val signedIn = combine(account.currentUser, account.entitlement, account.isPlus) { user, entitlement, isPlus ->
        AccountUiState(
            signedInEmail = user?.email,
            isSignedIn = user != null,
            isPlus = isPlus,
            plusExpiresAt = entitlement?.expiresAt,
            plusHasNoEndDate = entitlement?.hasNoEndDate ?: false,
            hasPlaySubscription = entitlement?.hasPlaySubscription ?: false,
            hasAppStoreSubscription = entitlement?.hasAppStoreSubscription ?: false,
        )
    }

    val state: StateFlow<AccountUiState> = combine(
        signedIn,
        account.plusProduct,
        combine(account.purchase, account.purchaseFailed, ::Pair),
        combine(account.linkState, account.pendingEmailLink, ::Pair),
        progress,
    ) { signedIn, product, (purchase, purchaseFailed), (linkState, pendingEmailLink), progress ->
        signedIn.copy(
            plusPrice = product?.formattedPrice,
            purchaseFailed = purchaseFailed || progress.purchaseLaunchFailed,
            hasUnlinkedPurchase = purchase != null && !signedIn.isPlus,
            linkState = linkState,
            needsEmailToFinishSignIn = pendingEmailLink != null,
            emailLinkSentTo = progress.emailLinkSentTo,
            isBusy = progress.isBusy,
            errorMessage = progress.errorMessage,
        )
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), AccountUiState())

    /**
     * Start the store's purchase flow for Pro (Google Play's, or the App Store's on iOS). Only
     * offered once signed in, so the purchase is tied to the account from the start.
     */
    fun subscribe(host: UiHost) {
        val started = account.launchPurchase(host)
        progress.update {
            it.copy(errorMessage = if (started) null else "The store couldn't start the purchase", purchaseLaunchFailed = !started)
        }
    }

    fun signInWithGoogle(host: UiHost) = runBusy {
        account.signInWithGoogle(host)
    }

    /**
     * Sign in with the ID token and raw nonce from Sign in with Apple (iOS)
     */
    fun signInWithApple(idToken: String, rawNonce: String) = runBusy {
        account.signInWithApple(idToken, rawNonce)
    }

    fun sendEmailLink(email: String) = runBusy {
        val error = account.sendEmailSignInLink(email)
        if (error == null) progress.update { it.copy(emailLinkSentTo = email.trim()) }
        error
    }

    fun finishEmailSignIn(email: String) = runBusy {
        account.completeEmailSignInWithAddress(email)
    }

    fun retryLink() {
        account.retryLink()
    }

    fun signOut() = runBusy {
        account.signOut()
        progress.update { it.copy(emailLinkSentTo = null) }
        null
    }

    fun deleteAccount() = runBusy {
        account.deleteAccount()
    }

    fun dismissError() {
        progress.update { it.copy(errorMessage = null) }
    }

    /**
     * Leaving the account screen dismisses a sign-in link still waiting for its address, so the
     * screen isn't opened for it again
     */
    override fun onCleared() {
        account.dismissPendingEmailLink()
    }

    /**
     * Run an account action, showing progress while it runs and its error (if any) afterwards
     *
     * @param action Returns an error message, or null on success
     */
    private fun runBusy(action: suspend () -> String?) {
        if (progress.value.isBusy) return
        progress.update { it.copy(isBusy = true, errorMessage = null) }
        viewModelScope.launch {
            var error: String? = null
            try {
                error = action()
            } finally {
                progress.update { it.copy(isBusy = false, errorMessage = error) }
            }
        }
    }
}
