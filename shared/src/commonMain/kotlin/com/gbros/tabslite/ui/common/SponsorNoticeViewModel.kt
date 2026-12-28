package com.gbros.tabslite.ui.common

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.gbros.tabslite.data.SponsorNotice
import com.gbros.tabslite.data.SponsorshipRepository
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

/** What the dialog about who sponsors Pro shows, over any screen */
data class SponsorNoticeUiState(
    /** Null while there's nothing to show */
    val notice: SponsorNotice? = null,
)

/** The dialog that says who sponsors the Pro the user has, when the app opens if it's for only their account, or else the first time they use a Pro feature */
class SponsorNoticeViewModel(
    /** Decides when it shows, and sends the thanks */
    private val sponsorships: SponsorshipRepository,
) : ViewModel() {
    /** What the dialog shows */
    val state: StateFlow<SponsorNoticeUiState> = sponsorships.notice.map(::SponsorNoticeUiState)
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), SponsorNoticeUiState())

    /** Closes the dialog and thanks everyone it names */
    fun onThank() {
        viewModelScope.launch { sponsorships.thank() }
    }

    /** Closes the dialog without thanking anyone; it isn't shown again until someone else sponsors Pro */
    fun onDismiss() {
        viewModelScope.launch { sponsorships.dismissNotice() }
    }
}
