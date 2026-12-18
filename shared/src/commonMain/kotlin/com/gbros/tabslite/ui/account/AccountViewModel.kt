package com.gbros.tabslite.ui.account

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.gbros.tabslite.data.AccountRepository
import com.gbros.tabslite.data.AccountUser
import com.gbros.tabslite.data.ProPurchases
import com.gbros.tabslite.data.TvSignInState
import com.gbros.tabslite.data.UiHost
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlin.time.Instant

data class AccountUiState(
    val signedInEmail: String? = null,
    val isSignedIn: Boolean = false,
    val isPlus: Boolean = false,
    val plusExpiresAt: Instant? = null,
    val plusHasNoEndDate: Boolean = false,
    val hasPlaySubscription: Boolean = false,
    val hasAppStoreSubscription: Boolean = false,

    /** Null if Pro can't be bought on this device */
    val plusPrice: String? = null,
    val purchaseFailed: Boolean = false,
    val hasUnlinkedPurchase: Boolean = false,
    val linkState: AccountRepository.LinkState = AccountRepository.LinkState.Idle,
    val emailLinkSentTo: String? = null,

    /**
     * A sign-in link opened the app on a device that didn't request it, so the user needs to enter
     * their email address to finish signing in
     */
    val needsEmailToFinishSignIn: Boolean = false,
    val isBusy: Boolean = false,
    val errorMessage: String? = null,
)

class AccountViewModel(private val account: AccountRepository) : ViewModel() {

    private data class Progress(
        val emailLinkSentTo: String? = null,
        val isBusy: Boolean = false,
        val errorMessage: String? = null,
        val purchaseLaunchFailed: Boolean = false,
    )

    private val progress = MutableStateFlow(Progress())

    private data class Account(
        val user: AccountUser?,
        val entitlement: AccountRepository.Entitlement?,
        val isPlus: Boolean,
        val product: ProPurchases.Product?,
        val purchase: ProPurchases.Purchase?,
        val purchaseFailed: Boolean,
        val linkState: AccountRepository.LinkState,
        val pendingEmailLink: String?,
    )

    private val accountState = combine(
        combine(account.currentUser, account.entitlement, account.isPlus, ::Triple),
        combine(account.plusProduct, account.purchase, account.purchaseFailed, ::Triple),
        combine(account.linkState, account.pendingEmailLink, ::Pair),
    ) { (user, entitlement, isPlus), (product, purchase, purchaseFailed), (linkState, pendingEmailLink) ->
        Account(user, entitlement, isPlus, product, purchase, purchaseFailed, linkState, pendingEmailLink)
    }

    /**
     * The account's flows all hold a value already, so the screen starts from them, and a signed in
     * user never sees the signed out screen first
     */
    private fun currentAccount() = Account(
        user = account.currentUser.value,
        entitlement = account.entitlement.value,
        isPlus = account.isPlus.value,
        product = account.plusProduct.value,
        purchase = account.purchase.value,
        purchaseFailed = account.purchaseFailed.value,
        linkState = account.linkState.value,
        pendingEmailLink = account.pendingEmailLink.value,
    )

    val state: StateFlow<AccountUiState> = combine(accountState, progress, ::uiState)
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), uiState(currentAccount(), progress.value))

    private fun uiState(account: Account, progress: Progress) = AccountUiState(
        signedInEmail = account.user?.email,
        isSignedIn = account.user != null,
        isPlus = account.isPlus,
        plusExpiresAt = account.entitlement?.expiresAt,
        plusHasNoEndDate = account.entitlement?.hasNoEndDate ?: false,
        hasPlaySubscription = account.entitlement?.hasPlaySubscription ?: false,
        hasAppStoreSubscription = account.entitlement?.hasAppStoreSubscription ?: false,
        plusPrice = account.product?.formattedPrice,
        purchaseFailed = account.purchaseFailed || progress.purchaseLaunchFailed,
        hasUnlinkedPurchase = account.purchase != null && !account.isPlus,
        linkState = account.linkState,
        needsEmailToFinishSignIn = account.pendingEmailLink != null,
        emailLinkSentTo = progress.emailLinkSentTo,
        isBusy = progress.isBusy,
        errorMessage = progress.errorMessage,
    )

    private val tvCodesRequested = MutableStateFlow(0)

    /** Only while a TV's screen shows it, so nothing is asked of the backend otherwise */
    @OptIn(ExperimentalCoroutinesApi::class)
    val tvSignIn: StateFlow<TvSignInState> = tvCodesRequested.flatMapLatest { account.tvSignIn() }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(), TvSignInState.Starting)

    fun onNewTvCode() = tvCodesRequested.update { it + 1 }

    /** Only offered once signed in, so the purchase is tied to the account from the start. */
    fun subscribe(host: UiHost) {
        val started = account.launchPurchase(host)
        progress.update {
            it.copy(errorMessage = if (started) null else "The store couldn't start the purchase", purchaseLaunchFailed = !started)
        }
    }

    fun signInWithGoogle(host: UiHost) = runBusy {
        account.signInWithGoogle(host)
    }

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

    /** [action] returns an error message, or null on success */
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
