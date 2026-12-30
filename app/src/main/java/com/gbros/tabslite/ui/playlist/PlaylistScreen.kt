package com.gbros.tabslite.ui.playlist

import androidx.compose.foundation.layout.padding
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.LifecycleResumeEffect
import com.gbros.tabslite.ui.common.SongFilterActions
import com.gbros.tabslite.ui.common.SongFilterRow
import com.gbros.tabslite.ui.common.SongFilterSummary
import com.gbros.tabslite.ui.common.SongListHeader
import com.gbros.tabslite.ui.common.SongListUiState
import com.gbros.tabslite.ui.common.SortBy
import com.gbros.tabslite.ui.common.currentWindowSize
import com.gbros.tabslite.ui.common.navigationBarPadding
import com.gbros.tabslite.ui.common.rememberFindFieldState
import com.gbros.tabslite.ui.common.SongSelectionTagsDialog
import com.gbros.tabslite.ui.common.SongSelectionPlaylistsDialog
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
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalUriHandler
import com.gbros.tabslite.ui.common.FeedbackSheet
import com.gbros.tabslite.ui.common.InviteLinksChoice
import com.gbros.tabslite.ui.common.RemovePersonDialog
import com.gbros.tabslite.ui.common.supportEmailUri
import com.gbros.tabslite.data.PlaylistExportFormat
import com.gbros.tabslite.utilities.LocalIsTv
import com.gbros.tabslite.utilities.Screenshot
import com.gbros.tabslite.utilities.tryOpenUri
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
import com.gbros.tabslite.ui.common.ConfirmDeleteDialog
import com.gbros.tabslite.appContainer
import com.gbros.tabslite.data.playlist.PlaylistEntry
import com.gbros.tabslite.ui.common.SongSelectionActions
import com.gbros.tabslite.ui.common.SongSelectionRemoveDialog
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
        val viewModel = viewModel { PlaylistViewModel(playlistId, app.playlists, app.tags, app.playHistory, app.account, app.feedback, app.reviews, app.playlistExporter) }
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
        val actions = remember(viewModel) {
            PlaylistActions(
                onTitleChange = viewModel::titleChanged,
                onDescriptionChange = viewModel::descriptionChanged,
                onSort = viewModel::sort,
                filter = SongFilterActions(
                    onOpen = viewModel::openFilter,
                    onClose = viewModel::closeFilter,
                    onTextChange = viewModel::setFilterText,
                    onToggle = viewModel::toggleFilter,
                    onClear = viewModel::clearFilter,
                ),
                onMoveEntry = viewModel::moveEntry,
                onRemoveEntry = viewModel::entryRemoved,
                onDeletePlaylist = viewModel::playlistDeleted,
                onExport = viewModel::export,
                onStopExport = viewModel::cancelExport,
                onExportClosed = viewModel::onExportClosed,
                onUserMessageShown = viewModel::onUserMessageShown,
                onSendFeedback = viewModel::sendFeedback,
            )
        }
        val sharingActions = remember(viewModel) {
            PlaylistSharingActions(
                onShareWithLink = viewModel::share,
                onStopSharing = viewModel::stopSharing,
                onInvite = viewModel::invite,
                onLoadPeople = viewModel::loadPeople,
                onRemoveMember = viewModel::askToRemoveMember,
                onConfirmRemoveMember = viewModel::onRemoveMemberConfirmed,
                onDismissRemoveMember = viewModel::onRemoveMemberDismissed,
                onDismissError = viewModel::dismissShareError,
            )
        }
        val selectionActions = remember(viewModel) {
            SongSelectionActions(
                onToggleSong = viewModel::toggleSongSelected,
                onSelectSongs = viewModel::selectSongs,
                onClear = viewModel::clearSongSelection,
                onCreatePlaylist = viewModel::createPlaylistForSelectedSongs,
                onChangePlaylists = viewModel::changeSelectedSongsPlaylists,
                onChangeTags = viewModel::changeSelectedSongsTags,
                onAddToFavorites = viewModel::addSelectedSongsToFavorites,
                onRemove = viewModel::removeSelectedSongs,
            )
        }

        TabListDetail(tabPane) { openTab ->
            PlaylistScreen(
                state = state,
                actions = actions,
                sharingActions = sharingActions,
                selectionActions = selectionActions,
                onNavigateToAccount = onNavigateToAccount,
                onNavigateToPlaylistEntry = { id -> openTab(TabTarget.PlaylistEntry(id, TabSource.PLAYLIST)) { onNavigateToTabByPlaylistEntryId(id) } },
                onNavigateBack = onNavigateBack
            )
        }
    }
}

/** Edits to a playlist and its songs, and how they are shown */
class PlaylistActions(
    /** Saves the playlist's new title */
    val onTitleChange: (newTitle: String) -> Unit = {},
    /** Saves the playlist's new description */
    val onDescriptionChange: (newDescription: String) -> Unit = {},
    /** The user picked how to sort the songs on this screen */
    val onSort: (SortBy) -> Unit = {},
    /** Filtering the songs on this screen */
    val filter: SongFilterActions = SongFilterActions(),
    /** Move the song in an entry to just after (if `after`) or before the one in `targetEntryId` */
    val onMoveEntry: (entryId: Int, targetEntryId: Int, after: Boolean) -> Unit = { _, _, _ -> },
    /** Removes a song from the playlist */
    val onRemoveEntry: (entry: PlaylistEntry) -> Unit = {},
    /** Deletes the playlist and its entries */
    val onDeletePlaylist: () -> Unit = {},
    /** Exports the playlist's songs to the folder the user picked (a URI), or a song list to the file they picked */
    val onExport: (format: PlaylistExportFormat, destination: String) -> Unit = { _, _ -> },
    /** Ends the export after the song it's on */
    val onStopExport: () -> Unit = {},
    /** The user closed the export's result */
    val onExportClosed: () -> Unit = {},
    /** The snackbar finished showing [PlaylistUiState.userMessage] */
    val onUserMessageShown: () -> Unit = {},
    /** Sends feedback from the feedback form; the email is null if the user left it out */
    val onSendFeedback: (message: String, email: String?, screenshot: Screenshot?) -> Unit = { _, _, _ -> },
)

/** Sharing a playlist, with a link or with people */
class PlaylistSharingActions(
    /** Shares the playlist with a link (or gets the link it already has), to send */
    val onShareWithLink: () -> Unit = {},
    /** Stops sharing the playlist, so its link stops working */
    val onStopSharing: () -> Unit = {},
    /** Makes a new invite link to the playlist (Pro), to send */
    val onInvite: () -> Unit = {},
    /** Read who the playlist is shared with, for the share dialog */
    val onLoadPeople: () -> Unit = {},
    /** Asks before removing someone ([PlaylistUiState.confirmingRemoval]) */
    val onRemoveMember: (uid: String) -> Unit = {},
    /** Removes the person [onRemoveMember] asked about, doing what the user chose with the invite links that still work */
    val onConfirmRemoveMember: (links: InviteLinksChoice) -> Unit = {},
    /** Doesn't remove the person [onRemoveMember] asked about */
    val onDismissRemoveMember: () -> Unit = {},
    /** The user closed the sharing error */
    val onDismissError: () -> Unit = {},
)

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
    var showFeedbackSheet by rememberSaveable { mutableStateOf(false) }
    var showPlaylistsDialog by rememberSaveable { mutableStateOf(false) }
    var showExportDialog by rememberSaveable { mutableStateOf(false) }
    var showTagsDialog by rememberSaveable { mutableStateOf(false) }
    var showRemoveSongsDialog by rememberSaveable { mutableStateOf(false) }
    val uriHandler = LocalUriHandler.current
    val focusManager = LocalFocusManager.current
    val context = LocalContext.current
    val shareError = state.shareError
    val find = rememberFindFieldState(actions.filter)
    val filter = state.list.filter
    val isShort = currentWindowSize().isShortAndWide

    // the last one composed goes first, so the filter row's own Back has to come after these
    // while songs are picked, back stops picking them (handled by the selection bar)
    BackHandler(enabled = !state.selection.isSelecting) {
        onNavigateBack()
    }
    BackHandler(enabled = filter != null && !state.selection.isSelecting, onBack = actions.filter.onClose)

    // on a TV the row is under the sort, where the remote gets to it
    val filterRow = filter.takeUnless { LocalIsTv.current }
    Column {
        Box {
            PlaylistHeader(
                title = state.title,
                description = state.description,
                onTitleChange = actions.onTitleChange,
                onDescriptionChange = actions.onDescriptionChange,
                onNavigateBack = onNavigateBack,
                onDeletePlaylist = { showDeleteConfirmation = true },
                onSendFeedback = {
                    focusManager.clearFocus()  // saves an edited title or description first
                    if (state.sendsFeedbackByEmail) {
                        uriHandler.tryOpenUri(supportEmailUri(context, subject = "Tabs Lite feedback"))
                    } else {
                        showFeedbackSheet = true
                    }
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
                        if (!state.isPlus && state.shareLink == null && state.memberCount == 0) showProNeeded = true else showShareDialog = true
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
                        SongListHeader(state.list, find, stringResource(R.string.playlist_find_hint), actions.onSort, actions.filter)
                        if (filter != null && filterRow == null) SongFilterRow(filter, find, place = "playlist", onToggle = actions.filter.onToggle)
                    }
                },
            )

            if (state.selection.isSelecting) {
                SongSelectionTopBar(
                    selection = state.selection,
                    songs = state.songs,
                    actions = selectionActions,
                    onPlaylistsClick = { showPlaylistsDialog = true },
                    onTagsClick = { showTagsDialog = true },
                    onRemoveClick = { showRemoveSongsDialog = true },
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
                onReorder = actions.onMoveEntry,
                onRemove = { actions.onRemoveEntry(it.entry) },
                selectedEntryIds = state.selection.selectedEntryIds,
                onToggleSelected = selectionActions.onToggleSong,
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
                            onToggle = actions.filter.onToggle,
                            onClear = find.onClear,
                        )
                    }
                },
            )
        }
        if (filterRow != null) SongFilterRow(filterRow, find, place = "playlist", onToggle = actions.filter.onToggle)
    }

    PlaylistExportDialogs(
        choosing = showExportDialog,
        onChoosingDone = { showExportDialog = false },
        playlistTitle = state.title,
        state = state.songExport,
        actions = actions,
    )

    if (showPlaylistsDialog) {
        SongSelectionPlaylistsDialog(state.selection, selectionActions, onDismiss = { showPlaylistsDialog = false })
    }

    if (showTagsDialog) SongSelectionTagsDialog(state.selection, selectionActions, onDismiss = { showTagsDialog = false })

    if (showRemoveSongsDialog) {
        SongSelectionRemoveDialog(
            title = stringResource(R.string.playlist_entry_remove_confirm_title),
            selection = state.selection,
            actions = selectionActions,
            onDismiss = { showRemoveSongsDialog = false },
        )
    }

    if (showDeleteConfirmation) {
        ConfirmDeleteDialog(
            title = stringResource(R.string.playlist_delete_confirm_title),
            text = stringResource(R.string.playlist_delete_confirm_message),
            onConfirm = {
                showDeleteConfirmation = false
                actions.onDeletePlaylist()
                onNavigateBack()
            },
            onDismiss = { showDeleteConfirmation = false }
        )
    }

    if (showProNeeded) {
        ProNeededPrompt(
            text = R.string.message_playlist_share_pro_needed,
            onGetPro = onNavigateToAccount,
            onDismiss = { showProNeeded = false },
            onUnlocked = { showShareDialog = true },
        )
    }

    if (showShareDialog) {
        LaunchedEffect(state.memberCount) {
            if (state.memberCount > 0) sharingActions.onLoadPeople()
        }
        SharePlaylistDialog(
            state = state,
            onShareWithLink = sharingActions.onShareWithLink,
            onSendLink = { link -> sendLink(context, link, state.title) },
            onStopSharing = sharingActions.onStopSharing,
            onCreateInvite = sharingActions.onInvite,
            onRemoveMember = sharingActions.onRemoveMember,
            onRetryPeople = sharingActions.onLoadPeople,
            onGetPro = { showShareDialog = false; sharingActions.onDismissRemoveMember(); onNavigateToAccount() },
            // a removal it was asking about goes with it, rather than showing when it's opened again
            onDismiss = {
                showShareDialog = false
                sharingActions.onDismissRemoveMember()
                actions.onUserMessageShown()  // the dialog showed it
            },
        )
        state.confirmingRemoval?.let { asking ->
            RemovePersonDialog(
                state = asking,
                isTab = false,
                onConfirm = sharingActions.onConfirmRemoveMember,
                onDismiss = sharingActions.onDismissRemoveMember,
            )
        }
    }

    if (showFeedbackSheet) {
        FeedbackSheet(
            title = stringResource(R.string.feedback_title),
            defaultEmail = state.accountEmail,
            isPro = state.isPlus,
            onSend = { message, email, screenshot ->
                showFeedbackSheet = false
                actions.onSendFeedback(message, email, screenshot)
            },
            onDismiss = { showFeedbackSheet = false }
        )
    }

    if (shareError != null) {
        AlertDialog(
            onDismissRequest = sharingActions.onDismissError,
            title = { Text(stringResource(R.string.error)) },
            text = { Text(stringResource(shareError.stringRes())) },
            confirmButton = { TextButton(onClick = sharingActions.onDismissError) { Text(stringResource(R.string.generic_action_close)) } },
        )
    }

    UserMessageSnackbarHost(
        // the share dialog shows it while it's open, as it covers the snackbar
        message = state.userMessage.takeUnless { showShareDialog },
        onMessageShown = actions.onUserMessageShown,
    )
}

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
            actions = PlaylistActions(),
            sharingActions = PlaylistSharingActions(),
            selectionActions = SongSelectionActions(),
            onNavigateToAccount = {},
            onNavigateToPlaylistEntry = {},
            onNavigateBack = {},
        )
    }
}
