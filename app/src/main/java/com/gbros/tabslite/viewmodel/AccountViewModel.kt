package com.gbros.tabslite.viewmodel

import android.app.Activity
import android.content.Context
import androidx.lifecycle.LiveData
import androidx.lifecycle.MutableLiveData
import androidx.lifecycle.ViewModel
import androidx.lifecycle.asLiveData
import androidx.lifecycle.map
import androidx.lifecycle.viewModelScope
import com.gbros.tabslite.data.DataAccess
import com.gbros.tabslite.utilities.AccountManager
import com.gbros.tabslite.utilities.BillingManager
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
    @Assisted private val dataAccess: DataAccess
) : ViewModel(), IAccountViewState {

    //#region dependency injection factory

    @AssistedFactory
    interface AccountViewModelFactory {
        fun create(dataAccess: DataAccess): AccountViewModel
    }

    //#endregion

    //#region view state

    override val signedInEmail: LiveData<String?> = AccountManager.currentUser.asLiveData().map { it?.email }

    override val isSignedIn: LiveData<Boolean> = AccountManager.currentUser.asLiveData().map { it != null }

    override val isPlus: LiveData<Boolean> = AccountManager.isPlus.asLiveData()

    override val plusExpiresAt: LiveData<Date?> = AccountManager.entitlement.asLiveData().map { it?.expiresAt }

    override val plusHasNoEndDate: LiveData<Boolean> = AccountManager.entitlement.asLiveData().map { it?.hasNoEndDate ?: false }

    override val hasPlaySubscription: LiveData<Boolean> = AccountManager.entitlement.asLiveData().map { it?.hasPlaySubscription ?: false }

    override val plusPrice: LiveData<String?> = BillingManager.plusProduct.asLiveData().map { product ->
        product?.subscriptionOfferDetails?.firstOrNull()?.pricingPhases?.pricingPhaseList?.lastOrNull()?.formattedPrice
    }

    override val hasUnlinkedPurchase: LiveData<Boolean> =
        combine(BillingManager.purchase, AccountManager.isPlus) { purchase, plus -> purchase != null && !plus }.asLiveData()

    override val linkState: LiveData<AccountManager.LinkState> = AccountManager.linkState.asLiveData()

    override val emailLinkSentTo = MutableLiveData<String?>(null)

    override val needsEmailToFinishSignIn: LiveData<Boolean> = AccountManager.pendingEmailLink.asLiveData().map { it != null }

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
        val accountId = AccountManager.obfuscatedAccountId() ?: return
        if (!BillingManager.launchPurchase(activity, accountId)) {
            errorMessage.value = "Google Play couldn't start the purchase"
        }
    }

    fun signInWithGoogle(activityContext: Context) = runBusy {
        AccountManager.signInWithGoogle(activityContext)
    }

    fun sendEmailLink(context: Context, email: String) = runBusy {
        val error = AccountManager.sendEmailSignInLink(context, dataAccess, email)
        if (error == null) emailLinkSentTo.postValue(email.trim())
        error
    }

    fun finishEmailSignIn(email: String) = runBusy {
        AccountManager.completeEmailSignInWithAddress(dataAccess, email)
    }

    fun retryLink() {
        AccountManager.retryLink()
    }

    fun signOut(context: Context) = runBusy {
        AccountManager.signOut(context)
        emailLinkSentTo.postValue(null)
        null
    }

    fun deleteAccount(context: Context) = runBusy {
        AccountManager.deleteAccount(context)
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
