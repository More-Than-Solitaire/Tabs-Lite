package com.gbros.tabslite.ui.playlist

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalUriHandler
import com.gbros.tabslite.ui.common.FeedbackSheet
import com.gbros.tabslite.ui.common.supportEmailUri
import com.gbros.tabslite.utilities.Screenshot
import com.gbros.tabslite.utilities.tryOpenUri
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.res.stringResource
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.navigation.NavController
import androidx.navigation.NavGraphBuilder
import androidx.navigation.compose.composable
import androidx.navigation.toRoute
import com.gbros.tabslite.R
import com.gbros.tabslite.appContainer
import com.gbros.tabslite.data.playlist.Playlist
import com.gbros.tabslite.data.playlist.PlaylistEntry
import com.gbros.tabslite.data.playlist.PlaylistTab
import com.gbros.tabslite.data.tab.Tab
import com.gbros.tabslite.ui.common.SongSelectionAddDialog
import com.gbros.tabslite.ui.common.SongSelectionTopBar
import com.gbros.tabslite.ui.common.PhoneAndTabletPreviews
import com.gbros.tabslite.ui.common.TabListDetail
import com.gbros.tabslite.ui.common.TabPane
import com.gbros.tabslite.ui.common.TabTarget
import com.gbros.tabslite.utilities.UsageMetrics.TabSource
import com.gbros.tabslite.ui.common.UserMessageSnackbarHost
import com.gbros.tabslite.ui.common.stringRes
import com.gbros.tabslite.ui.common.sendLink
import com.gbros.tabslite.ui.theme.AppTheme
import kotlinx.serialization.Serializable

/**
 * One of the user's playlists
 */
@Serializable
data class PlaylistRoute(val playlistId: Int)

fun NavController.navigateToPlaylistDetail(playlistId: Int) {
    navigate(PlaylistRoute(playlistId))
}

fun NavGraphBuilder.playlistDetailScreen(
    onNavigateToTabByPlaylistEntryId: (Int) -> Unit,
    onNavigateToPlus: () -> Unit,
    onNavigateBack: () -> Unit,
    /** Shows a tab beside the playlist on a wide window */
    tabPane: TabPane? = null,
) {
    composable<PlaylistRoute> { navBackStackEntry ->
        val playlistId = navBackStackEntry.toRoute<PlaylistRoute>().playlistId
        val app = LocalContext.current.appContainer
        val viewModel = viewModel { PlaylistViewModel(playlistId, app.playlists, app.account, app.feedback) }
        val state by viewModel.state.collectAsStateWithLifecycle()
        val context = LocalContext.current
        // sent from here, with the current activity, once the ViewModel made the link
        LaunchedEffect(state.linkToSend) {
            state.linkToSend?.let { link ->
                sendLink(context, link, state.title)
                viewModel.onLinkSent()
            }
        }

        TabListDetail(tabPane) { openTab ->
            PlaylistScreen(
                state = state,
                titleChanged = viewModel::titleChanged,
                descriptionChanged = viewModel::descriptionChanged,
                entryMoved = viewModel::moveEntry,
                entryRemoved = viewModel::entryRemoved,
                playlistDeleted = viewModel::playlistDeleted,
                sharePlaylist = viewModel::share,
                stopSharing = viewModel::stopSharing,
                invite = viewModel::invite,
                loadPeople = viewModel::loadPeople,
                removeMember = viewModel::removeMember,
                dismissShareError = viewModel::dismissShareError,
                onToggleSongSelected = viewModel::toggleSongSelected,
                onClearSongSelection = viewModel::clearSongSelection,
                onChooseSelectionTargetPlaylist = viewModel::chooseSelectionTargetPlaylist,
                onCreateSelectionTargetPlaylist = viewModel::createSelectionTargetPlaylist,
                onAddSelectedSongsToPlaylist = viewModel::addSelectedSongsToPlaylist,
                onUserMessageShown = viewModel::onUserMessageShown,
                onSendFeedback = viewModel::sendFeedback,
                navigateToPlus = onNavigateToPlus,
                navigateToTabByPlaylistEntryId = { id -> openTab(TabTarget.PlaylistEntry(id, TabSource.PLAYLIST)) { onNavigateToTabByPlaylistEntryId(id) } },
                navigateBack = onNavigateBack
            )
        }
    }
}

@Composable
fun PlaylistScreen(
    state: PlaylistUiState,
    titleChanged: (newTitle: String) -> Unit,
    descriptionChanged: (newDescription: String) -> Unit,
    entryMoved: (entryId: Int, targetEntryId: Int, after: Boolean) -> Unit,
    entryRemoved: (entry: PlaylistEntry) -> Unit,
    playlistDeleted: () -> Unit,
    sharePlaylist: () -> Unit,
    stopSharing: () -> Unit,
    invite: () -> Unit = {},
    loadPeople: () -> Unit = {},
    removeMember: (uid: String) -> Unit = {},
    dismissShareError: () -> Unit,
    onToggleSongSelected: (entryId: Int) -> Unit,
    onClearSongSelection: () -> Unit,
    onChooseSelectionTargetPlaylist: (Playlist) -> Unit,
    onCreateSelectionTargetPlaylist: (title: String, description: String) -> Unit,
    onAddSelectedSongsToPlaylist: () -> Unit,
    onUserMessageShown: () -> Unit,
    onSendFeedback: (message: String, email: String?, screenshot: Screenshot?) -> Unit = { _, _, _ -> },
    navigateToPlus: () -> Unit,
    navigateToTabByPlaylistEntryId: (Int) -> Unit,
    navigateBack: () -> Unit
) {
    var deletePlaylistConfirmationDialogShowing by remember { mutableStateOf(false) }
    var shareDialogShowing by remember { mutableStateOf(false) }
    var feedbackSheetShowing by rememberSaveable { mutableStateOf(false) }
    var showAddSongsDialog by rememberSaveable { mutableStateOf(false) }
    if (showAddSongsDialog) {
        SongSelectionAddDialog(
            selection = state.selection,
            onChooseTarget = onChooseSelectionTargetPlaylist,
            onCreateTarget = onCreateSelectionTargetPlaylist,
            onAddToPlaylist = onAddSelectedSongsToPlaylist,
            onDismiss = { showAddSongsDialog = false },
        )
    }
    val uriHandler = LocalUriHandler.current
    val focusManager = LocalFocusManager.current
    val context = LocalContext.current
    val title = state.title
    val shareLink = state.shareLink
    val shareError = state.shareError

    Column(
        modifier = Modifier
    ) {
        Box {
            PlaylistHeader(
                title = state.title,
                description = state.description,
                titleChanged = titleChanged,
                descriptionChanged = descriptionChanged,
                navigateBack = navigateBack,
                deletePlaylist = {
                    deletePlaylistConfirmationDialogShowing = true
                },
                sendFeedback = {
                    focusManager.clearFocus()  // saves an edited title or description first
                    if (state.sendsFeedbackByEmail) {
                        uriHandler.tryOpenUri(supportEmailUri(context, subject = "Tabs Lite feedback"))
                    } else {
                        feedbackSheetShowing = true
                    }
                },
                // playlists can't be shared without accounts
                sharePlaylist = if (state.canShare) {
                    {
                        focusManager.clearFocus()  // saves an edited title or description first
                        // without Pro, the owner can still see and remove the people it's shared with
                        if (!state.isPlus && shareLink == null && state.memberCount == 0) navigateToPlus() else shareDialogShowing = true
                    }
                } else null,
                isShared = shareLink != null,
                isSharedWithPeople = state.memberCount > 0,
            )

            // while songs are picked, a bar to add them to another playlist covers the title bar
            if (state.selection.isSelecting) {
                SongSelectionTopBar(
                    selection = state.selection,
                    onClear = onClearSongSelection,
                    onAddToPlaylistClick = { showAddSongsDialog = true },
                )
            }
        }

        if (state.isUpdatingShare) {
            LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
        }

        PlaylistSongList(
            songs = state.songs,
            isLoading = state.isLoading,
            navigateToTabByPlaylistEntryId = {entryId ->
                focusManager.clearFocus()  // this will trigger saving the playlist title and description if changed
                navigateToTabByPlaylistEntryId(entryId)
            },
            onReorder = entryMoved,
            onRemove = { entryRemoved(it.entry) },
            selectedEntryIds = state.selection.selectedEntryIds,
            onToggleSelected = onToggleSongSelected,
        )
    }

    if (deletePlaylistConfirmationDialogShowing) {
        DeletePlaylistConfirmationDialog(
            onConfirm = { deletePlaylistConfirmationDialogShowing = false; playlistDeleted(); navigateBack() },
            onDismiss = { deletePlaylistConfirmationDialogShowing = false }
        )
    }

    if (shareDialogShowing) {
        LaunchedEffect(state.memberCount) {
            if (state.memberCount > 0) loadPeople()
        }
        SharePlaylistDialog(
            state = state,
            onShareWithLink = sharePlaylist,
            onSendLink = { link -> sendLink(context, link, title) },
            onStopSharing = stopSharing,
            onCreateInvite = invite,
            onRemoveMember = removeMember,
            onGetPro = { shareDialogShowing = false; navigateToPlus() },
            onDismiss = { shareDialogShowing = false },
        )
    }

    if (feedbackSheetShowing) {
        FeedbackSheet(
            title = stringResource(R.string.feedback_title),
            defaultEmail = state.accountEmail,
            isPro = state.isPlus,
            onSend = { message, email, screenshot ->
                feedbackSheetShowing = false
                onSendFeedback(message, email, screenshot)
            },
            onDismiss = { feedbackSheetShowing = false }
        )
    }

    if (shareError != null) {
        AlertDialog(
            onDismissRequest = dismissShareError,
            title = { Text(stringResource(R.string.error)) },
            text = { Text(stringResource(shareError.stringRes())) },
            confirmButton = { TextButton(onClick = dismissShareError) { Text(stringResource(R.string.generic_action_close)) } },
        )
    }

    UserMessageSnackbarHost(
        message = state.userMessage,
        onMessageShown = onUserMessageShown,
    )

    // while songs are picked, back stops picking them (handled by the selection bar)
    BackHandler(enabled = !state.selection.isSelecting) {
        navigateBack()
    }
}

@Composable @PhoneAndTabletPreviews
private fun PlaylistViewPreview() {
    AppTheme {
        PlaylistScreen(
            state = PlaylistUiState(
                title = "Playlist title",
                description = "Playlist description",
                songs = createListOfTabWithPlaylistEntry(3),
                isPlus = true,
                shareLink = "https://tabslite.com/playlist/abc123",
            ),
            navigateToTabByPlaylistEntryId = {},
            titleChanged = {},
            descriptionChanged = {},
            entryMoved = { _, _, _ -> },
            entryRemoved = {},
            navigateBack = {},
            playlistDeleted = {},
            sharePlaylist = {},
            stopSharing = {},
            dismissShareError = {},
            onToggleSongSelected = {},
            onClearSongSelection = {},
            onChooseSelectionTargetPlaylist = {},
            onCreateSelectionTargetPlaylist = { _, _ -> },
            onAddSelectedSongsToPlaylist = {},
            onUserMessageShown = {},
            navigateToPlus = {}
        )
    }
}

private fun createListOfTabWithPlaylistEntry(size: Int): List<PlaylistTab> {
    val listOfEntries = mutableListOf<PlaylistTab>()
    for (id in 0..size) {
        listOfEntries.add(
            PlaylistTab(
            tab = Tab(tabId = (id * 20).toString(), songId = "12", songName = "Song $id", artistName = "Artist name", versionsCount = 4, type = "Chords", part = "part", version = 2, tonalityName = "D", versionDescription = "version desc"),
            entry = PlaylistEntry(entryId = id, playlistId = 1, tabId = (id * 20).toString(), nextEntryId = if (id < size) id + 1 else null, prevEntryId = if (id > 0) id - 1 else null, dateAdded = 0, transpose = 0),
        )
        )
    }

    return listOfEntries
}
