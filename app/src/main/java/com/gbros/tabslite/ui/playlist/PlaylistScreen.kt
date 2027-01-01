package com.gbros.tabslite.ui.playlist

import androidx.compose.foundation.layout.padding
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.LifecycleResumeEffect
import com.gbros.tabslite.ui.common.SongSelectionDialogs
import com.gbros.tabslite.ui.common.SongSelectionDialog
import com.gbros.tabslite.ui.common.SongFilterRow
import com.gbros.tabslite.ui.common.SongFilterSummary
import com.gbros.tabslite.ui.common.SongListHeader
import com.gbros.tabslite.ui.common.SongListUiState
import com.gbros.tabslite.ui.common.SortBy
import com.gbros.tabslite.ui.common.currentWindowSize
import com.gbros.tabslite.ui.common.navigationBarPadding
import com.gbros.tabslite.ui.common.rememberFindFieldState
import com.gbros.tabslite.ui.common.ProNeededPrompt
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
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import com.gbros.tabslite.ui.common.rememberFeedback
import com.gbros.tabslite.ui.common.RemovePersonDialog
import com.gbros.tabslite.utilities.LocalIsTv
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.res.stringResource
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.navigation.NavController
import androidx.navigation.NavGraphBuilder
import com.gbros.tabslite.ui.common.opaqueScreen
import androidx.navigation.toRoute
import com.gbros.tabslite.R
import com.gbros.tabslite.data.ProFeature
import com.gbros.tabslite.ui.common.ConfirmDeleteDialog
import com.gbros.tabslite.appContainer
import com.gbros.tabslite.data.playlist.PlaylistEntry
import com.gbros.tabslite.ui.common.SongSelectionActions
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

/** One of the user's playlists */
@Serializable
data class PlaylistRoute(val playlistId: Int)

/** Opens the user's playlist with [playlistId] */
fun NavController.navigateToPlaylist(playlistId: Int) {
    navigate(PlaylistRoute(playlistId))
}

/** Registers the playlist screen's destination */
fun NavGraphBuilder.playlistScreen(
    onNavigateToTabByPlaylistEntryId: (Int) -> Unit,
    onNavigateToAccount: () -> Unit,
    onNavigateBack: () -> Unit,
    /** Shows a tab beside the playlist on a wide window */
    tabPane: TabPane? = null,
) {
    opaqueScreen<PlaylistRoute> { navBackStackEntry ->
        val playlistId = navBackStackEntry.toRoute<PlaylistRoute>().playlistId
        val context = LocalContext.current
        val app = context.appContainer
        val viewModel = viewModel { app.viewModels.playlist(playlistId) }
        val state by viewModel.state.collectAsStateWithLifecycle()
        LifecycleResumeEffect(viewModel) {
            viewModel.onShown()
            onPauseOrDispose {}
        }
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
                actions = viewModel,
                sharingActions = viewModel,
                selectionActions = viewModel,
                onNavigateToAccount = onNavigateToAccount,
                onNavigateToPlaylistEntry = { id -> openTab(TabTarget.PlaylistEntry(id, TabSource.PLAYLIST)) { onNavigateToTabByPlaylistEntryId(id) } },
                onNavigateBack = onNavigateBack
            )
        }
    }
}

/** One of the user's playlists: its editable title and description, its songs, and sharing */
@Composable
fun PlaylistScreen(
    state: PlaylistUiState,
    actions: PlaylistActions,
    sharingActions: PlaylistSharingActions,
    selectionActions: SongSelectionActions,
    onNavigateToAccount: () -> Unit,
    onNavigateToPlaylistEntry: (entryId: Int) -> Unit,
    onNavigateBack: () -> Unit
) {
    var showDeleteConfirmation by rememberSaveable { mutableStateOf(false) }
    // saved like the confirmation of removing someone, which is in the ViewModel and shows over it
    var showShareDialog by rememberSaveable { mutableStateOf(false) }
    var showProNeeded by rememberSaveable { mutableStateOf(false) }
    val sendFeedback = rememberFeedback(
        defaultEmail = state.accountEmail,
        isPro = state.isPlus,
        byEmail = state.sendsFeedbackByEmail,
        onSend = actions::sendFeedback,
    )
    var selectionDialog by rememberSaveable { mutableStateOf<SongSelectionDialog?>(null) }
    var showExportDialog by rememberSaveable { mutableStateOf(false) }
    val focusManager = LocalFocusManager.current
    val context = LocalContext.current
    val shareError = state.shareError
    val find = rememberFindFieldState(actions)
    val filter = state.list.filter
    val isShort = currentWindowSize().isShortAndWide

    // the last one composed goes first, so the filter row's own Back has to come after these
    // while songs are picked, back stops picking them (handled by the selection bar)
    BackHandler(enabled = !state.selection.isSelecting) {
        onNavigateBack()
    }
    BackHandler(enabled = filter != null && !state.selection.isSelecting, onBack = actions::closeFilter)

    // on a TV the row is under the sort, where the remote gets to it
    val filterRow = filter.takeUnless { LocalIsTv.current }
    Column {
        Box {
            PlaylistHeader(
                title = state.title,
                description = state.description,
                onTitleChange = actions::titleChanged,
                onDescriptionChange = actions::descriptionChanged,
                onNavigateBack = onNavigateBack,
                onDeletePlaylist = { showDeleteConfirmation = true },
                onSendFeedback = {
                    focusManager.clearFocus()  // saves an edited title or description first
                    sendFeedback()
                },
                // a TV has nowhere to pick to save files
                onExport = if (state.canExport && !LocalIsTv.current) {
                    {
                        focusManager.clearFocus()  // saves an edited title, which names the files' folder, first
                        showExportDialog = true
                    }
                } else null,
                // playlists can't be shared without accounts
                onSharePlaylist = if (state.canShare) {
                    {
                        focusManager.clearFocus()  // saves an edited title or description first
                        // without Pro, the owner can still see and remove the people it's shared with
                        if (!state.isPlus && !state.isCheckingPro && state.shareLink == null && state.memberCount == 0) showProNeeded = true else showShareDialog = true
                    }
                } else null,
                isShared = state.shareLink != null,
                isSharedWithPeople = state.memberCount > 0,
                // with the keyboard open there's little room for the songs, above all in landscape; the selection bar covers the title
                showTitle = !isShort || filterRow == null || state.selection.isSelecting,
                showDescription = filter == null,
                controlsBesideDescription = isShort,
                songControls = {
                    if (!state.isEmpty) Column(modifier = Modifier.padding(start = 8.dp, end = 8.dp, top = 8.dp)) {
                        SongListHeader(state.list, find, stringResource(R.string.playlist_find_hint), actions::sort, actions)
                        if (filter != null && filterRow == null) SongFilterRow(filter, find, place = "playlist", onToggle = actions::toggleFilter)
                    }
                },
            )

            if (state.selection.isSelecting) {
                SongSelectionTopBar(
                    selection = state.selection,
                    songs = state.songs,
                    actions = selectionActions,
                    onOpenDialog = { selectionDialog = it },
                    removeLabel = stringResource(R.string.playlist_song_remove),
                )
            }
        }

        if (state.isUpdatingShare) {
            LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
        }

        Box(modifier = Modifier.weight(1f)) {
            PlaylistSongList(
                songs = state.songs,
                newResponseTabIds = state.newResponseTabIds,
                tagsOfTabs = state.tagsOfTabs,
                isLoading = state.isLoading,
                onNavigateToPlaylistEntry = { entryId ->
                    focusManager.clearFocus()  // saves an edited title or description first
                    onNavigateToPlaylistEntry(entryId)
                },
                onReorder = actions::moveEntry,
                onRemove = { actions.entryRemoved(it.entry) },
                selectedEntryIds = state.selection.selectedEntryIds,
                onToggleSelected = selectionActions::toggleSongSelected,
                canReorder = state.canReorder,
                emptyListText = stringResource(if (state.isEmpty) R.string.playlist_empty_description else R.string.playlist_filter_no_results),
                lastPlayed = state.list.lastPlayed,
                timesPlayed = state.list.timesPlayed,
                // the filter row ends above the navigation bar and the keyboard
                bottomPadding = if (filterRow == null) navigationBarPadding(extra = 8.dp).calculateBottomPadding() else 8.dp,
                header = filter?.takeIf { it.isFiltering }?.let {
                    {
                        SongFilterSummary(
                            filter = it,
                            countText = pluralStringResource(R.plurals.playlist_filter_count, it.totalCount, it.shownCount, it.totalCount),
                            onToggle = actions::toggleFilter,
                            onClear = find.onClear,
                        )
                    }
                },
            )
        }
        if (filterRow != null) SongFilterRow(filterRow, find, place = "playlist", onToggle = actions::toggleFilter)
    }

    PlaylistExportDialogs(
        choosing = showExportDialog,
        onChoosingDone = { showExportDialog = false },
        playlistTitle = state.title,
        state = state.songExport,
        actions = actions,
    )

    SongSelectionDialogs(
        open = selectionDialog,
        selection = state.selection,
        actions = selectionActions,
        removeTitle = stringResource(R.string.playlist_entry_remove_confirm_title),
        onDismiss = { selectionDialog = null },
    )

    if (showDeleteConfirmation) {
        ConfirmDeleteDialog(
            title = stringResource(R.string.playlist_delete_confirm_title),
            text = stringResource(R.string.playlist_delete_confirm_message),
            onConfirm = {
                showDeleteConfirmation = false
                actions.playlistDeleted()
                onNavigateBack()
            },
            onDismiss = { showDeleteConfirmation = false }
        )
    }

    if (showProNeeded) {
        ProNeededPrompt(
            feature = ProFeature.SharePlaylist,
            onGetPro = onNavigateToAccount,
            onDismiss = { showProNeeded = false },
            onUnlocked = { showShareDialog = true },
        )
    }

    if (showShareDialog) {
        LaunchedEffect(state.memberCount) {
            if (state.memberCount > 0) sharingActions.loadPeople()
        }
        SharePlaylistDialog(
            state = state,
            onShareWithLink = sharingActions::share,
            onSendLink = { link -> sendLink(context, link, state.title) },
            onStopSharing = sharingActions::stopSharing,
            onCreateInvite = sharingActions::invite,
            onRemoveMember = sharingActions::askToRemoveMember,
            onRetryPeople = sharingActions::loadPeople,
            onGetPro = { showShareDialog = false; sharingActions.onRemoveMemberDismissed(); onNavigateToAccount() },
            onProOffered = sharingActions::onProNeeded,
            // a removal it was asking about goes with it, rather than showing when it's opened again
            onDismiss = {
                showShareDialog = false
                sharingActions.onRemoveMemberDismissed()
                actions.onUserMessageShown()  // the dialog showed it
            },
        )
        state.confirmingRemoval?.let { asking ->
            RemovePersonDialog(
                state = asking,
                isTab = false,
                onConfirm = sharingActions::onRemoveMemberConfirmed,
                onDismiss = sharingActions::onRemoveMemberDismissed,
            )
        }
    }

    if (shareError != null) {
        AlertDialog(
            onDismissRequest = sharingActions::dismissShareError,
            title = { Text(stringResource(R.string.error)) },
            text = { Text(stringResource(shareError.stringRes())) },
            confirmButton = { TextButton(onClick = sharingActions::dismissShareError) { Text(stringResource(R.string.generic_action_close)) } },
        )
    }

    UserMessageSnackbarHost(
        // the share dialog shows it while it's open, as it covers the snackbar
        message = state.userMessage.takeUnless { showShareDialog },
        onMessageShown = actions::onUserMessageShown,
    )
}

/** Does nothing, for previews and for tests of what the screen shows */
object NoPlaylistActions : PlaylistActions, PlaylistSharingActions, SongSelectionActions

/** Preview of [PlaylistScreen] for a playlist shared with a link */
@Composable @PhoneAndTabletPreviews
private fun PlaylistScreenPreview() {
    AppTheme {
        PlaylistScreen(
            state = PlaylistUiState(
                title = "Playlist title",
                description = "Playlist description",
                list = SongListUiState(playlistSongsForPreview(4), SortBy.PlaylistOrder),
                isPlus = true,
                shareLink = "https://tabslite.com/playlist/abc123",
            ),
            actions = NoPlaylistActions,
            sharingActions = NoPlaylistActions,
            selectionActions = NoPlaylistActions,
            onNavigateToAccount = {},
            onNavigateToPlaylistEntry = {},
            onNavigateBack = {},
        )
    }
}
