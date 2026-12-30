package com.gbros.tabslite.ui.drafts

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Delete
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
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.navigation.NavController
import androidx.navigation.NavGraphBuilder
import com.gbros.tabslite.ui.common.opaqueScreen
import com.gbros.tabslite.R
import com.gbros.tabslite.appContainer
import com.gbros.tabslite.data.tab.DraftSummary
import com.gbros.tabslite.ui.common.BackButton
import com.gbros.tabslite.ui.common.CenteredListWidth
import com.gbros.tabslite.ui.common.InfoCard
import com.gbros.tabslite.ui.common.PhoneAndTabletPreviews
import com.gbros.tabslite.ui.common.UserMessage
import com.gbros.tabslite.ui.common.UserMessageSnackbarHost
import com.gbros.tabslite.ui.common.editedAgo
import com.gbros.tabslite.ui.common.label
import com.gbros.tabslite.ui.common.navigationBarPadding
import com.gbros.tabslite.ui.theme.AppTheme
import kotlinx.serialization.Serializable

/** The list of the user's unfinished tabs */
@Serializable
data object DraftsRoute

/** Opens the list of the user's unfinished tabs */
fun NavController.navigateToDrafts() {
    navigate(DraftsRoute)
}

/** Registers the list of the user's unfinished tabs */
fun NavGraphBuilder.draftsScreen(onNavigateToDraft: (DraftSummary) -> Unit, onNavigateBack: () -> Unit) {
    opaqueScreen<DraftsRoute> {
        val app = LocalContext.current.appContainer
        val viewModel = viewModel { DraftsViewModel(app.tabs) }
        val state by viewModel.state.collectAsStateWithLifecycle()
        DraftsScreen(
            state = state,
            onOpen = onNavigateToDraft,
            onDelete = { viewModel.delete(it.editor) },
            onUserMessageShown = viewModel::onUserMessageShown,
            onUserMessageAction = viewModel::onUserMessageAction,
            onNavigateBack = onNavigateBack,
        )
    }
}

/** The user's unfinished tabs, each opening the editor where they left off */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun DraftsScreen(
    state: DraftsUiState,
    onOpen: (DraftSummary) -> Unit,
    onDelete: (DraftSummary) -> Unit,
    onUserMessageShown: () -> Unit,
    onUserMessageAction: (UserMessage.Action) -> Unit,
    onNavigateBack: () -> Unit,
) {
    Column(modifier = Modifier.fillMaxSize()) {
        TopAppBar(
            title = { Text(stringResource(R.string.title_drafts)) },
            navigationIcon = { BackButton(onClick = onNavigateBack) },
        )
        if (state.drafts.isNotEmpty()) {
            CenteredListWidth(contentPadding = navigationBarPadding()) { padding ->
                LazyColumn(contentPadding = padding, verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    items(state.drafts, key = { it.editor }) { draft ->
                        DraftRow(draft, onOpen = { onOpen(draft) }, onDelete = { onDelete(draft) }, modifier = Modifier.animateItem())
                    }
                }
            }
        } else if (!state.isLoading) {
            Box(modifier = Modifier.padding(16.dp)) { InfoCard(stringResource(R.string.message_no_drafts)) }
        }
    }

    UserMessageSnackbarHost(message = state.userMessage, onMessageShown = onUserMessageShown, onAction = onUserMessageAction)
}

/** One draft: its song (or, without one, how the tab starts), what it will be and when it was last edited, with a button that deletes it */
@Composable
private fun DraftRow(draft: DraftSummary, onOpen: () -> Unit, onDelete: () -> Unit, modifier: Modifier = Modifier) {
    val song = when {
        draft.songName.isNotBlank() -> listOf(draft.songName, draft.artistName).filter { it.isNotBlank() }.joinToString(" · ")
        draft.songId == null -> stringResource(R.string.draft_no_song)
        // its name hadn't loaded when it was saved
        else -> draft.firstLine.ifBlank { draft.kind.label() }
    }
    Card(modifier = modifier) {
        ListItem(
            headlineContent = { Text(song, maxLines = 2, overflow = TextOverflow.Ellipsis) },
            supportingContent = {
                Column {
                    if (draft.songId == null && draft.songName.isBlank() && draft.firstLine.isNotBlank()) {
                        Text(draft.firstLine, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                    Text(listOfNotNull(draft.kind.label(), draft.editedAgo()).joinToString(" · "))
                }
            },
            trailingContent = {
                IconButton(onClick = onDelete) {
                    Icon(Icons.Default.Delete, contentDescription = stringResource(R.string.action_delete_draft, song))
                }
            },
            colors = ListItemDefaults.colors(containerColor = Color.Transparent),
            modifier = Modifier.clickable(onClick = onOpen),
        )
    }
}

/** Preview of [DraftsScreen] with a draft of each kind, one without a song and one with no known date */
@Composable @PhoneAndTabletPreviews
private fun DraftsScreenPreview() {
    val now = System.currentTimeMillis()
    AppTheme {
        DraftsScreen(
            state = DraftsUiState(
                listOf(
                    DraftSummary("new", songId = null, songName = "", artistName = "", firstLine = "Today is gonna be the day", editedAt = now - 300_000),
                    DraftSummary("version:1", songId = "1", songName = "Wonderwall", artistName = "Oasis", firstLine = "", editedAt = now - 90_000_000),
                    DraftSummary("fix:2", songId = "2", songName = "Yesterday", artistName = "The Beatles", firstLine = "", editedAt = now - 400_000_000),
                    DraftSummary("own:3", songId = "3", songName = "Three Little Birds", artistName = "Bob Marley", firstLine = "", editedAt = null),
                ),
            ),
            onOpen = {},
            onDelete = {},
            onUserMessageShown = {},
            onUserMessageAction = {},
            onNavigateBack = {},
        )
    }
}
