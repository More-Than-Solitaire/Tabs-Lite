package com.gbros.tabslite.viewmodel

import android.app.Activity
import android.content.Context
import androidx.lifecycle.LiveData
import androidx.lifecycle.MutableLiveData
import androidx.lifecycle.ViewModel
import androidx.lifecycle.asLiveData
import androidx.lifecycle.map
import androidx.lifecycle.viewModelScope
import com.gbros.tabslite.data.AccountRepository
import com.gbros.tabslite.view.account.IAccountViewState
import dagger.assisted.Assisted
import dagger.assisted.AssistedFactory
import dagger.assisted.AssistedInject
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.launch
import java.util.Date

@HiltViewModel(assistedFactory = AccountViewModel.AccountViewModelFactory::class)
class AccountViewModel
@AssistedInject constructor(
    @Assisted private val account: AccountRepository
) : ViewModel(), IAccountViewState {

    //#region dependency injection factory

    @AssistedFactory
    interface AccountViewModelFactory {
        fun create(account: AccountRepository): AccountViewModel
    }

    //#endregion

    //#region view state

    override val signedInEmail: LiveData<String?> = account.currentUser.asLiveData().map { it?.email }

    override val isSignedIn: LiveData<Boolean> = account.currentUser.asLiveData().map { it != null }

    override val isPlus: LiveData<Boolean> = account.isPlus.asLiveData()

    override val plusExpiresAt: LiveData<Date?> = account.entitlement.asLiveData().map { it?.expiresAt }

    override val plusHasNoEndDate: LiveData<Boolean> = account.entitlement.asLiveData().map { it?.hasNoEndDate ?: false }

    override val hasPlaySubscription: LiveData<Boolean> = account.entitlement.asLiveData().map { it?.hasPlaySubscription ?: false }

    override val plusPrice: LiveData<String?> = account.plusProduct.asLiveData().map { product ->
        product?.subscriptionOfferDetails?.firstOrNull()?.pricingPhases?.pricingPhaseList?.lastOrNull()?.formattedPrice
    }

    override val hasUnlinkedPurchase: LiveData<Boolean> =
        combine(account.purchase, account.isPlus) { purchase, plus -> purchase != null && !plus }.asLiveData()

    override val linkState: LiveData<AccountRepository.LinkState> = account.linkState.asLiveData()

    override val emailLinkSentTo = MutableLiveData<String?>(null)

    override val needsEmailToFinishSignIn: LiveData<Boolean> = account.pendingEmailLink.asLiveData().map { it != null }

    override val isBusy = MutableLiveData(false)

    override val errorMessage = MutableLiveData<String?>(null)

    //#endregion

    //#region actions

    /**
     * Start the Play purchase flow for Plus. Only offered once signed in, so the purchase is tied to
     * the account from the start.
     */
    fun subscribe(activity: Activity) {
        errorMessage.value = null
        if (!account.launchPurchase(activity)) {
            errorMessage.value = "Google Play couldn't start the purchase"
        }
    }

    fun signInWithGoogle(activityContext: Context) = runBusy {
        account.signInWithGoogle(activityContext)
    }

    fun sendEmailLink(email: String) = runBusy {
        val error = account.sendEmailSignInLink(email)
        if (error == null) emailLinkSentTo.postValue(email.trim())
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
        emailLinkSentTo.postValue(null)
        null
    }

    fun deleteAccount() = runBusy {
        account.deleteAccount()
    }

    fun dismissError() {
        errorMessage.value = null
    }

    /**
     * Run an account action, showing progress while it runs and its error (if any) afterwards
     *
     * @param action Returns an error message, or null on success
     */
    private fun runBusy(action: suspend () -> String?) {
        if (isBusy.value == true) return
        isBusy.value = true
        errorMessage.value = null
        viewModelScope.launch {
            try {
                errorMessage.value = action()
            } finally {
                isBusy.value = false
            }
        }
    }

    //#endregion
}
