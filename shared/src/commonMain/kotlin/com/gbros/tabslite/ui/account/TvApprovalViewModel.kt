package com.gbros.tabslite.ui.account

import androidx.lifecycle.SavedStateHandle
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

/** What the screen that signs a TV in to this account shows */
data class TvApprovalUiState(
    /** The TV's code, normalized */
    val code: String = "",
    /** Whether there's an account to sign the TV in to */
    val isSignedIn: Boolean = false,
    /** The signed in account's email address, or null if nobody is signed in or it has none */
    val signedInEmail: String? = null,
    /** Whether the code is being approved */
    val isBusy: Boolean = false,
    /** Cleared when the code is edited */
    val result: TvApproval? = null,
) {
    /** True when signed in and not busy, with a complete code that hasn't been approved yet */
    val canApprove: Boolean get() = isSignedIn && !isBusy && TvSignIn.isComplete(code) && result != TvApproval.Approved
}

/**
 * Signs a TV in to this device's account by the code the TV shows. A link can fill the code in ([linkCode]) but never
 * approves it: somebody could send a link with their own TV's code, to get into the account of whoever opens it.
 */
class TvApprovalViewModel(
    private val account: AccountRepository,
    linkCode: String?,
    /** Keeps an edited code when the process is stopped, as the screen keeps the text it shows */
    private val savedState: SavedStateHandle = SavedStateHandle(),
) : ViewModel() {
    /** The code, whether it's being approved, and what came of it */
    private data class Progress(val code: String, val isBusy: Boolean = false, val result: TvApproval? = null)

    /** This screen's own [Progress] */
    private val progress = MutableStateFlow(Progress(TvSignIn.normalizeCode(savedState[CODE_KEY] ?: linkCode.orEmpty())))

    /** What the screen shows */
    val state: StateFlow<TvApprovalUiState> = combine(account.currentUser, progress) { user, progress ->
        TvApprovalUiState(progress.code, user != null, user?.email, progress.isBusy, progress.result)
    }.stateIn(
        viewModelScope,
        SharingStarted.WhileSubscribed(5_000),
        TvApprovalUiState(progress.value.code, account.currentUser.value != null, account.currentUser.value?.email),
    )

    /** Sets the code, normalized, and clears the result; ignored while approving */
    fun onCodeChange(code: String) {
        progress.update { if (it.isBusy) it else it.copy(code = TvSignIn.normalizeCode(code), result = null) }
        savedState[CODE_KEY] = progress.value.code
    }

    /** Approves the code for the signed in account; does nothing while busy or if the code is incomplete */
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

    private companion object {
        /** The saved state key of the code */
        const val CODE_KEY = "code"
    }
}
