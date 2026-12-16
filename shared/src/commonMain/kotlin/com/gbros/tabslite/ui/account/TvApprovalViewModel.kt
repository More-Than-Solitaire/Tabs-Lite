package com.gbros.tabslite.ui.account

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.gbros.tabslite.data.AccountRepository
import com.gbros.tabslite.data.TvApproval
import com.gbros.tabslite.data.TvSignIn
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

/**
 * What the screen that signs a TV in shows
 *
 * @param code The TV's code as typed or scanned
 * @param signedInEmail The account the TV would be signed in to
 * @param isSignedIn Whether there's an account to sign it in to
 * @param result What came of approving the code, until it's edited
 */
data class TvApprovalUiState(
    val code: String = "",
    val isSignedIn: Boolean = false,
    val signedInEmail: String? = null,
    val isBusy: Boolean = false,
    val result: TvApproval? = null,
) {
    val canApprove: Boolean get() = isSignedIn && !isBusy && TvSignIn.isComplete(code) && result != TvApproval.Approved
}

/**
 * Signs a TV in to this device's account, by the code the TV shows
 *
 * A link can fill the code in ([linkCode]) but never approves it: somebody could send a link with the
 * code of their own TV, to get into the account of whoever opens it. It takes a tap on a screen that
 * says what it does.
 */
class TvApprovalViewModel(private val account: AccountRepository, linkCode: String?) : ViewModel() {
    private data class Progress(val code: String, val isBusy: Boolean = false, val result: TvApproval? = null)

    private val progress = MutableStateFlow(Progress(TvSignIn.normalizeCode(linkCode.orEmpty())))

    val state: StateFlow<TvApprovalUiState> = combine(account.currentUser, progress) { user, progress ->
        TvApprovalUiState(progress.code, user != null, user?.email, progress.isBusy, progress.result)
    }.stateIn(
        viewModelScope,
        SharingStarted.WhileSubscribed(5_000),
        TvApprovalUiState(progress.value.code, account.currentUser.value != null, account.currentUser.value?.email),
    )

    fun onCodeChange(code: String) = progress.update { if (it.isBusy) it else it.copy(code = TvSignIn.normalizeCode(code), result = null) }

    fun approve() {
        val code = progress.value.code
        if (progress.value.isBusy || !TvSignIn.isComplete(code)) return
        progress.update { it.copy(isBusy = true, result = null) }
        viewModelScope.launch {
            var result = TvApproval.Failed
            try {
                result = account.approveTvSignIn(code)
            } finally {
                progress.update { it.copy(isBusy = false, result = result) }
            }
        }
    }
}
