package com.gbros.tabslite.view.sharedplaylist

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.livedata.observeAsState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.LiveData
import androidx.lifecycle.MutableLiveData
import androidx.navigation.NavGraphBuilder
import androidx.navigation.NavType
import androidx.navigation.compose.composable
import androidx.navigation.navArgument
import androidx.navigation.navDeepLink
import com.gbros.tabslite.R
import com.gbros.tabslite.data.AppDatabase
import com.gbros.tabslite.data.sync.SharedPlaylist
import com.gbros.tabslite.ui.theme.AppTheme
import com.gbros.tabslite.view.card.ErrorCard
import com.gbros.tabslite.view.card.InfoCard
import com.gbros.tabslite.viewmodel.SharedPlaylistViewModel

private const val SHARE_ID_NAV_ARG = "shareId"
private const val SHARED_PLAYLIST_ROUTE = "shared-playlist/{$SHARE_ID_NAV_ARG}"

/**
 * A playlist someone shared, opened from its `https://tabslite.com/playlist/{shareId}` link
 */
fun NavGraphBuilder.sharedPlaylistScreen(
    onNavigateToTab: (tabId: String) -> Unit,
    onNavigateToPlus: () -> Unit,
    onSavedCopy: (playlistId: Int) -> Unit,
    onNavigateBack: () -> Unit,
) {
    composable(
        route = SHARED_PLAYLIST_ROUTE,
        arguments = listOf(navArgument(SHARE_ID_NAV_ARG) { type = NavType.StringType }),
        deepLinks = listOf(navDeepLink { uriPattern = SharedPlaylist.LINK_PATTERN }),
    ) { navBackStackEntry ->
        val shareId = navBackStackEntry.arguments!!.getString(SHARE_ID_NAV_ARG)!!
        val db = AppDatabase.getInstance(LocalContext.current)
        val viewModel: SharedPlaylistViewModel = hiltViewModel<SharedPlaylistViewModel, SharedPlaylistViewModel.SharedPlaylistViewModelFactory> { factory ->
            factory.create(shareId, db.dataAccess())
        }

        SharedPlaylistScreen(
            viewState = viewModel,
            onTabClick = onNavigateToTab,
            onSaveCopy = { viewModel.saveCopy(onSavedCopy) },
            onRetry = viewModel::retry,
            onNavigateToPlus = onNavigateToPlus,
            onNavigateBack = onNavigateBack,
        )
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SharedPlaylistScreen(
    viewState: ISharedPlaylistViewState,
    onTabClick: (tabId: String) -> Unit,
    onSaveCopy: () -> Unit,
    onRetry: () -> Unit,
    onNavigateToPlus: () -> Unit,
    onNavigateBack: () -> Unit,
) {
    val state = viewState.state.observeAsState(SharedPlaylistState.Loading).value
    val isSaving = viewState.isSaving.observeAsState(false).value

    Column(modifier = Modifier.fillMaxSize()) {
        TopAppBar(
            title = {
                val title = (state as? SharedPlaylistState.Loaded)?.playlist?.title
                Text(
                    text = if (title.isNullOrBlank()) stringResource(R.string.shared_playlist_title) else title,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            },
            navigationIcon = {
                IconButton(onClick = onNavigateBack) {
                    Icon(Icons.AutoMirrored.Filled.ArrowBack, stringResource(R.string.generic_action_back))
                }
            },
        )

        when (state) {
            SharedPlaylistState.Loading -> Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                CircularProgressIndicator()
            }
            SharedPlaylistState.NeedsSignIn, SharedPlaylistState.NeedsPlus -> Message(
                text = stringResource(
                    if (state == SharedPlaylistState.NeedsSignIn) R.string.shared_playlist_needs_sign_in else R.string.shared_playlist_needs_plus
                ),
                actionLabel = stringResource(
                    if (state == SharedPlaylistState.NeedsSignIn) R.string.shared_playlist_action_sign_in else R.string.plus_action_get
                ),
                onAction = onNavigateToPlus,
            )
            SharedPlaylistState.NotFound -> Message(text = stringResource(R.string.shared_playlist_not_found))
            SharedPlaylistState.Error -> Message(
                text = stringResource(R.string.shared_playlist_load_failed),
                isError = true,
                actionLabel = stringResource(R.string.generic_action_try_again),
                onAction = onRetry,
            )
            is SharedPlaylistState.Loaded -> LoadedPlaylist(state.playlist, isSaving, onTabClick, onSaveCopy)
        }
    }

    BackHandler {
        onNavigateBack()
    }
}

@Composable
private fun Message(text: String, isError: Boolean = false, actionLabel: String? = null, onAction: () -> Unit = {}) {
    Column(
        modifier = Modifier.padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        if (isError) ErrorCard(text) else InfoCard(text)
        if (actionLabel != null) {
            Button(onClick = onAction) { Text(actionLabel) }
        }
    }
}

@Composable
private fun LoadedPlaylist(
    playlist: SharedPlaylist.Snapshot,
    isSaving: Boolean,
    onTabClick: (tabId: String) -> Unit,
    onSaveCopy: () -> Unit,
) {
    LazyColumn(
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        if (playlist.description.isNotBlank()) {
            item { Text(text = playlist.description, style = MaterialTheme.typography.bodyLarge) }
        }
        item {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                    text = stringResource(R.string.shared_playlist_read_only),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Button(onClick = onSaveCopy, enabled = !isSaving) {
                    Text(stringResource(R.string.shared_playlist_action_save_copy))
                }
            }
        }
        if (playlist.entries.isEmpty()) {
            item { InfoCard(stringResource(R.string.shared_playlist_empty)) }
        }
        items(playlist.entries) { entry ->
            Card(modifier = Modifier.fillMaxWidth().clickable { onTabClick(entry.tabId) }) {
                Column(modifier = Modifier.padding(12.dp)) {
                    Text(
                        text = entry.songName.ifBlank { stringResource(R.string.shared_playlist_unnamed_tab) },
                        style = MaterialTheme.typography.titleMedium,
                        color = MaterialTheme.colorScheme.primary,
                    )
                    if (entry.artistName.isNotBlank()) {
                        Text(text = entry.artistName, style = MaterialTheme.typography.bodyMedium)
                    }
                }
            }
        }
    }
}

private class SharedPlaylistViewStateForTest(
    override val state: LiveData<SharedPlaylistState>,
    override val isSaving: LiveData<Boolean> = MutableLiveData(false),
) : ISharedPlaylistViewState

@Composable @Preview
private fun SharedPlaylistScreenPreview() {
    AppTheme {
        val playlist = SharedPlaylist.Snapshot(
            title = "Campfire songs",
            description = "Easy songs for the weekend",
            entries = listOf(
                SharedPlaylist.Entry("1", 0, "Wonderwall", "Oasis"),
                SharedPlaylist.Entry("2", 2, "Hallelujah", "Leonard Cohen"),
                SharedPlaylist.Entry("3", 0, "", ""),
            ),
        )
        SharedPlaylistScreen(SharedPlaylistViewStateForTest(MutableLiveData(SharedPlaylistState.Loaded(playlist))), {}, {}, {}, {}, {})
    }
}

@Composable @Preview
private fun SharedPlaylistScreenNeedsPlusPreview() {
    AppTheme {
        SharedPlaylistScreen(SharedPlaylistViewStateForTest(MutableLiveData(SharedPlaylistState.NeedsPlus)), {}, {}, {}, {}, {})
    }
}
