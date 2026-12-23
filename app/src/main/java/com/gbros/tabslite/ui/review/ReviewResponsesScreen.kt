package com.gbros.tabslite.ui.review

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material3.Card
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ListItem
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.navigation.NavController
import androidx.navigation.NavGraphBuilder
import androidx.navigation.compose.composable
import com.gbros.tabslite.R
import com.gbros.tabslite.appContainer
import com.gbros.tabslite.data.tab.ReviewResponse
import com.gbros.tabslite.ui.common.CenteredListWidth
import com.gbros.tabslite.ui.common.InfoCard
import com.gbros.tabslite.ui.common.NewReviewResponseIcon
import com.gbros.tabslite.ui.common.PhoneAndTabletPreviews
import com.gbros.tabslite.ui.common.navigationBarPadding
import com.gbros.tabslite.ui.theme.AppTheme
import kotlinx.serialization.Serializable

/** The list of what moderators answered about the user's tabs and fixes */
@Serializable
data object ReviewResponsesRoute

/** Opens the list of what moderators answered */
fun NavController.navigateToReviewResponses() {
    navigate(ReviewResponsesRoute)
}

/** Registers the list of what moderators answered */
fun NavGraphBuilder.reviewResponsesScreen(onNavigateToTab: (tabId: String) -> Unit, onNavigateBack: () -> Unit) {
    composable<ReviewResponsesRoute> {
        val app = LocalContext.current.appContainer
        val viewModel = viewModel { ReviewResponsesViewModel(app.reviews) }
        val state by viewModel.state.collectAsStateWithLifecycle()
        ReviewResponsesScreen(state = state, onNavigateToTab = onNavigateToTab, onNavigateBack = onNavigateBack)
    }
}

/** What moderators answered about each of the user's tabs and fixes, each opening its tab */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ReviewResponsesScreen(state: ReviewResponsesUiState, onNavigateToTab: (tabId: String) -> Unit, onNavigateBack: () -> Unit) {
    Column(modifier = Modifier.fillMaxSize()) {
        TopAppBar(
            title = { Text(stringResource(R.string.title_review_responses)) },
            navigationIcon = {
                IconButton(onClick = onNavigateBack) {
                    Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = stringResource(R.string.generic_action_back))
                }
            },
        )
        if (state.responses.isNotEmpty()) {
            CenteredListWidth(contentPadding = navigationBarPadding()) { padding ->
                LazyColumn(contentPadding = padding, verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    items(state.responses, key = { it.tabId }) { response ->
                        ReviewResponseRow(response, onClick = { onNavigateToTab(response.tabId) })
                    }
                }
            }
        } else if (!state.isLoading) {
            Box(modifier = Modifier.padding(16.dp)) { InfoCard(stringResource(R.string.message_no_review_responses)) }
        }
    }
}

/** One answer: the song, what was decided and why, with an icon if the user hasn't seen it */
@Composable
private fun ReviewResponseRow(response: ReviewResponse, onClick: () -> Unit) {
    Card {
        ListItem(
            overlineContent = { Text(response.outcome.title()) },
            headlineContent = { Text("${response.songName} · ${response.artistName}") },
            supportingContent = { Text(response.outcome.message(response.reason), modifier = Modifier.padding(top = 2.dp)) },
            leadingContent = if (response.isRead) null else { { NewReviewResponseIcon() } },
            trailingContent = { Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, contentDescription = null) },
            colors = ListItemDefaults.colors(containerColor = Color.Transparent),
            modifier = Modifier.clickable(onClick = onClick),
        )
    }
}

/** Preview of [ReviewResponsesScreen] with a new and a seen answer */
@Composable @PhoneAndTabletPreviews
private fun ReviewResponsesScreenPreview() {
    AppTheme {
        ReviewResponsesScreen(
            state = ReviewResponsesUiState(
                listOf(
                    ReviewResponse("1", accountUid = "", isFix = false, isApproved = true, songName = "Wonderwall", artistName = "Oasis"),
                    ReviewResponse("2", accountUid = "", isFix = true, isApproved = false, reason = "Please say why these chords should change.", isRead = true, songName = "Yesterday", artistName = "The Beatles"),
                ),
            ),
            onNavigateToTab = {},
            onNavigateBack = {},
        )
    }
}
