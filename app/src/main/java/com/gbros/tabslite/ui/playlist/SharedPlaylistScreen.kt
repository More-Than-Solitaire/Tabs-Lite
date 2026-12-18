package com.gbros.tabslite.ui.playlist

import com.gbros.tabslite.ui.common.UserMessageSnackbarHost
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.navigation.NavGraphBuilder
import androidx.navigation.compose.composable
import androidx.navigation.navDeepLink
import androidx.navigation.toRoute
import com.gbros.tabslite.R
import com.gbros.tabslite.appContainer
import com.gbros.tabslite.data.sync.SharedPlaylist
import com.gbros.tabslite.ui.common.navigationBarPadding
import com.gbros.tabslite.ui.theme.AppTheme
import com.gbros.tabslite.ui.common.TabListDetail
import com.gbros.tabslite.ui.common.TabPane
import com.gbros.tabslite.ui.common.TabTarget
import com.gbros.tabslite.utilities.UsageMetrics.TabSource
import com.gbros.tabslite.ui.common.ErrorCard
import com.gbros.tabslite.ui.common.InfoCard
import com.gbros.tabslite.ui.common.JoinWithInvite
import com.gbros.tabslite.data.sync.SharingRules
import kotlinx.serialization.Serializable

/**
 * A playlist someone shared, opened from its `https://tabslite.com/playlist/{shareId}` link, or
 * from an invite link to a playlist shared with specific people (`?invite={invite}`)
 */
@Serializable
data class SharedPlaylistRoute(
    /** The shared playlist's ID, from its link */
    val shareId: String,
    /** The secret of an invite to the playlist, from its invite link */
    val invite: String? = null,
)

/** Registers the shared playlist's destination and its deep link */
fun NavGraphBuilder.sharedPlaylistScreen(
    onNavigateToTab: (tabId: String) -> Unit,
    onSavedCopy: (playlistId: Int) -> Unit,
    onNavigateToAccount: () -> Unit,
    onNavigateBack: () -> Unit,
    /** Shows a tab beside the playlist on a wide window */
    tabPane: TabPane? = null,
) {
    composable<SharedPlaylistRoute>(
        deepLinks = listOf(navDeepLink { uriPattern = SharedPlaylist.INVITE_LINK_PATTERN }),
    ) { navBackStackEntry ->
        val route = navBackStackEntry.toRoute<SharedPlaylistRoute>()
        val shareId = route.shareId
        val app = LocalContext.current.appContainer
        // without accounts nobody can join, so an invite link opens like any other link
        val invite = SharingRules.inviteToJoin(route.invite, app.edition.accountsAvailable)
        val viewModel = viewModel { SharedPlaylistViewModel(shareId, app.playlists, app.account) }
        val state by viewModel.state.collectAsStateWithLifecycle()
        // the sheet to join a playlist opened from an invite link, which the user can close and reopen
        var showJoinSheet by rememberSaveable { mutableStateOf(invite != null) }
        // opened from here once it's saved, so it only replaces this screen if it's still shown
        LaunchedEffect(state.savedCopyPlaylistId) {
            state.savedCopyPlaylistId?.let { playlistId ->
                viewModel.onSavedCopyOpened()
                onSavedCopy(playlistId)
            }
        }

        TabListDetail(tabPane) { openTab ->
            SharedPlaylistScreen(
                state = state,
                onTabClick = { id -> openTab(TabTarget.Tab(id, TabSource.SHARED_PLAYLIST)) { onNavigateToTab(id) } },
                onSaveCopy = viewModel::saveCopy,
                onRetry = viewModel::retry,
                onUserMessageShown = viewModel::onUserMessageShown,
                onNavigateBack = onNavigateBack,
                onJoinClick = if (invite != null) { { showJoinSheet = true } } else null,
            )
        }

        if (invite != null) {
            JoinWithInvite(
                target = SharingRules.Target.Playlist,
                id = shareId,
                secret = invite,
                onJoined = viewModel::retry,
                onNavigateToAccount = onNavigateToAccount,
                visible = showJoinSheet,
                onDismiss = { showJoinSheet = false },
            )
        }
    }
}

/** A playlist someone shared, read-only: its songs, or a message (with Join, from an invite) if it can't be read */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SharedPlaylistScreen(
    state: SharedPlaylistUiState,
    onTabClick: (tabId: String) -> Unit,
    onSaveCopy: () -> Unit,
    onRetry: () -> Unit,
    onNavigateBack: () -> Unit,
    onUserMessageShown: () -> Unit = {},
    /** Opens the sheet to join a playlist opened from an invite link, after the user closed it; null if it wasn't opened from one */
    onJoinClick: (() -> Unit)? = null,
) {
    val status = state.status

    Column(modifier = Modifier.fillMaxSize()) {
        TopAppBar(
            title = {
                val title = (status as? SharedPlaylistUiState.Status.Loaded)?.playlist?.title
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

        when (status) {
            SharedPlaylistUiState.Status.Loading -> Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                CircularProgressIndicator()
            }
            SharedPlaylistUiState.Status.NotFound -> if (onJoinClick != null) {
                // a private playlist opened from an invite can't be read until the user joins it
                Message(
                    text = stringResource(R.string.shared_playlist_join_to_open),
                    cardAction = { TextButton(onClick = onJoinClick) { Text(stringResource(R.string.action_join_shared)) } },
                )
            } else {
                // without accounts, a playlist shared with people (not with a link) can't be opened
                Message(text = stringResource(if (state.notFoundMayBePrivate) R.string.shared_playlist_not_found_or_private else R.string.shared_playlist_not_found))
            }
            SharedPlaylistUiState.Status.Error -> Message(
                text = stringResource(R.string.shared_playlist_load_failed),
                isError = true,
                actionLabel = stringResource(R.string.generic_action_try_again),
                onAction = onRetry,
            )
            is SharedPlaylistUiState.Status.Loaded -> LoadedPlaylist(status, state.isSaving, state.showSharedByPro, onTabClick, onSaveCopy)
        }
    }

    UserMessageSnackbarHost(message = state.userMessage, onMessageShown = onUserMessageShown)

    BackHandler {
        onNavigateBack()
    }
}

/** A message card in place of the playlist, with an optional button under it and [cardAction] in it */
@Composable
private fun Message(
    text: String,
    isError: Boolean = false,
    actionLabel: String? = null,
    onAction: () -> Unit = {},
    cardAction: (@Composable () -> Unit)? = null,
) {
    Column(
        modifier = Modifier.padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        if (isError) ErrorCard(text, cardAction) else InfoCard(text, cardAction)
        if (actionLabel != null) {
            Button(onClick = onAction) { Text(actionLabel) }
        }
    }
}

/** The loaded playlist: its description, Save a copy (unless the user is a member), and its songs, locked ones with a lock */
@Composable
private fun LoadedPlaylist(
    loaded: SharedPlaylistUiState.Status.Loaded,
    isSaving: Boolean,
    showSharedByPro: Boolean,
    onTabClick: (tabId: String) -> Unit,
    onSaveCopy: () -> Unit,
) {
    val playlist = loaded.playlist
    LazyColumn(
        contentPadding = navigationBarPadding(extra = 16.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        if (playlist.description.isNotBlank()) {
            item { Text(text = playlist.description, style = MaterialTheme.typography.bodyLarge) }
        }
        item {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                // only Pro subscribers can share playlists (an edition without accounts has no Pro to mention)
                if (showSharedByPro) {
                    Text(text = stringResource(R.string.shared_playlist_shared_by_pro), style = MaterialTheme.typography.bodyLarge)
                }
                Text(
                    text = stringResource(if (playlist.isMember) R.string.shared_playlist_member_description else R.string.shared_playlist_read_only),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                // saving a copy of a playlist shared with the user (and its private tabs) isn't offered yet
                if (!playlist.isMember) {
                    Button(onClick = onSaveCopy, enabled = !isSaving) {
                        Text(stringResource(R.string.shared_playlist_action_save_copy))
                    }
                }
                if (loaded.isJoiningTabs) {
                    LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
                }
            }
        }
        if (playlist.entries.isEmpty()) {
            item { InfoCard(stringResource(R.string.shared_playlist_empty)) }
        }
        items(playlist.entries) { entry ->
            val locked = entry.tabId in loaded.lockedTabIds
            Card(modifier = Modifier.fillMaxWidth().clickable(enabled = !locked) { onTabClick(entry.tabId) }) {
                Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(12.dp)) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = entry.songName.ifBlank { stringResource(R.string.shared_playlist_unnamed_tab) },
                            style = MaterialTheme.typography.titleMedium,
                            color = if (locked) MaterialTheme.colorScheme.onSurfaceVariant else MaterialTheme.colorScheme.primary,
                        )
                        if (entry.artistName.isNotBlank()) {
                            Text(text = entry.artistName, style = MaterialTheme.typography.bodyMedium)
                        }
                        if (locked) {
                            Text(
                                text = stringResource(R.string.shared_playlist_locked_tab),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }
                    if (locked) {
                        Icon(Icons.Default.Lock, contentDescription = null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
            }
        }
    }
}

/** Preview of [SharedPlaylistScreen] with a loaded playlist */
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
        SharedPlaylistScreen(SharedPlaylistUiState(SharedPlaylistUiState.Status.Loaded(playlist)), {}, {}, {}, {})
    }
}

/** Preview of [SharedPlaylistScreen] for a playlist that wasn't found */
@Composable @Preview
private fun SharedPlaylistScreenNotFoundPreview() {
    AppTheme {
        SharedPlaylistScreen(SharedPlaylistUiState(SharedPlaylistUiState.Status.NotFound), {}, {}, {}, {})
    }
}
