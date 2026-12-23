package com.gbros.tabslite.ui.review

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.gbros.tabslite.data.ReviewResponseRepository
import com.gbros.tabslite.data.tab.ReviewResponse
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn

/** What the list of moderators' answers shows */
data class ReviewResponsesUiState(
    /** Latest first, including the seen ones the user can still act on */
    val responses: List<ReviewResponse> = emptyList(),
    /** Whether [responses] hasn't been read yet, so the screen shows nothing rather than an empty list */
    val isLoading: Boolean = false,
)

/** The list of what moderators answered about the user's tabs and fixes, each opening its tab */
class ReviewResponsesViewModel(reviews: ReviewResponseRepository) : ViewModel() {
    /** What the screen shows */
    val state: StateFlow<ReviewResponsesUiState> = reviews.responses
        .map { ReviewResponsesUiState(it) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), ReviewResponsesUiState(isLoading = true))
}
