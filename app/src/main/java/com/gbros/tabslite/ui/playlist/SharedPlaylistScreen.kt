package com.gbros.tabslite.ui.playlist

import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.runtime.remember
import androidx.compose.ui.res.pluralStringResource
import androidx.lifecycle.compose.LifecycleResumeEffect
import com.gbros.tabslite.data.playlist.PlaylistEntry
import com.gbros.tabslite.data.playlist.PlaylistTab
import com.gbros.tabslite.data.tab.Tab
import com.gbros.tabslite.ui.common.CenteredListWidth
import com.gbros.tabslite.ui.common.FindFieldState
import com.gbros.tabslite.ui.common.SongFilterActions
import com.gbros.tabslite.ui.common.SongFilterRow
import com.gbros.tabslite.ui.common.SongFilterSummary
import com.gbros.tabslite.ui.common.SongListHeader
import com.gbros.tabslite.ui.common.SongListUiState
import com.gbros.tabslite.ui.common.SortBy
import com.gbros.tabslite.ui.common.playsLabel
import com.gbros.tabslite.ui.common.rememberFindFieldState
import com.gbros.tabslite.utilities.LocalIsTv
import com.gbros.tabslite.ui.common.currentWindowSize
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
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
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
import com.gbros.tabslite.ui.common.opaqueScreen
import androidx.navigation.navDeepLink
import androidx.navigation.toRoute
import com.gbros.tabslite.R
import com.gbros.tabslite.ui.common.BackButton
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
    onNavigateToSignIn: () -> Unit,
    onNavigateBack: () -> Unit,
    /** Shows a tab beside the playlist on a wide window */
    tabPane: TabPane? = null,
) {
    opaqueScreen<SharedPlaylistRoute>(
        deepLinks = listOf(navDeepLink { uriPattern = SharedPlaylist.INVITE_LINK_PATTERN }),
    ) { navBackStackEntry ->
        val route = navBackStackEntry.toRoute<SharedPlaylistRoute>()
        val shareId = route.shareId
        val app = LocalContext.current.appContainer
        // without accounts nobody can join, so an invite link opens like any other link
        val invite = SharingRules.inviteToJoin(route.invite, app.edition.accountsAvailable)
        val viewModel = viewModel { SharedPlaylistViewModel(shareId, app.playlists, app.tags, app.playHistory, app.account) }
        val state by viewModel.state.collectAsStateWithLifecycle()
        LifecycleResumeEffect(viewModel) {
            viewModel.onShown()
            onPauseOrDispose {}
        }
        val listActions = remember(viewModel) {
            SharedPlaylistListActions(
                onSort = viewModel::sort,
                filter = SongFilterActions(viewModel::openFilter, viewModel::closeFilter, viewModel::setFilterText, viewModel::toggleFilter, viewModel::clearFilter),
                onDownloadDetails = viewModel::downloadDetails,
            )
        }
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
                listActions = listActions,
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
                onNavigateToSignIn = onNavigateToSignIn,
                visible = showJoinSheet,
                onDismiss = { showJoinSheet = false },
            )
        }
    }
}

/** What the user does to see a shared playlist's songs another way */
class SharedPlaylistListActions(
    /** The user picked how to sort the songs */
    val onSort: (SortBy) -> Unit = {},
    /** Filtering the songs */
    val filter: SongFilterActions = SongFilterActions(),
    /** Downloads the songs' tabs, for more filters or after it failed */
    val onDownloadDetails: () -> Unit = {},
)

/** A playlist someone shared, read-only: its songs, or a message (with Join, from an invite) if it can't be read */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SharedPlaylistScreen(
    state: SharedPlaylistUiState,
    listActions: SharedPlaylistListActions,
    onTabClick: (tabId: String) -> Unit,
    onSaveCopy: () -> Unit,
    onRetry: () -> Unit,
    onNavigateBack: () -> Unit,
    onUserMessageShown: () -> Unit = {},
    /** Opens the sheet to join a playlist opened from an invite link, after the user closed it; null if it wasn't opened from one */
    onJoinClick: (() -> Unit)? = null,
) {
    val status = state.status
    val find = rememberFindFieldState(listActions.filter)
    val isFilterOpen = status is SharedPlaylistUiState.Status.Loaded && state.list.filter != null
    // with the keyboard open there's little room for the songs in landscape
    val showTitle = !isFilterOpen || LocalIsTv.current || !currentWindowSize().isShortAndWide

    // the last one composed goes first, so the filter row's own Back has to come after these
    BackHandler {
        onNavigateBack()
    }
    BackHandler(enabled = isFilterOpen, onBack = listActions.filter.onClose)

    Column(modifier = Modifier.fillMaxSize()) {
        if (showTitle) TopAppBar(
            title = {
                val title = (status as? SharedPlaylistUiState.Status.Loaded)?.playlist?.title
                Text(
                    text = if (title.isNullOrBlank()) stringResource(R.string.shared_playlist_title) else title,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            },
            navigationIcon = { BackButton(onClick = onNavigateBack) },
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
            is SharedPlaylistUiState.Status.Loaded -> LoadedPlaylist(status, state, listActions, find, isUnderStatusBar = !showTitle, onTabClick, onSaveCopy)
        }
    }

    UserMessageSnackbarHost(message = state.userMessage, onMessageShown = onUserMessageShown)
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

/** The loaded playlist: how it's sorted and filtered, and under that, scrolling, what's said about it and its songs */
@Composable
private fun ColumnScope.LoadedPlaylist(
    loaded: SharedPlaylistUiState.Status.Loaded,
    state: SharedPlaylistUiState,
    listActions: SharedPlaylistListActions,
    find: FindFieldState,
    /** Whether there's no title above it */
    isUnderStatusBar: Boolean,
    onTabClick: (tabId: String) -> Unit,
    onSaveCopy: () -> Unit,
) {
    val filter = state.list.filter
    // on a TV the row is under the sort, where the remote gets to it
    val isTv = LocalIsTv.current
    val isDownloading = state.songDetails == SongDetails.Downloading
    val filterRow: (@Composable () -> Unit)? = filter?.let {
        {
            SongFilterRow(
                it, find, place = "shared_playlist", onToggle = listActions.filter.onToggle,
                onMoreFilters = listActions.onDownloadDetails.takeIf { state.hasMoreFilters },
            )
        }
    }
    val sides = WindowInsetsSides.Horizontal

    if (loaded.playlist.entries.isNotEmpty()) {
        Column(
            modifier = Modifier
                .windowInsetsPadding(WindowInsets.safeDrawing.only(if (isUnderStatusBar) sides + WindowInsetsSides.Top else sides))
                .padding(horizontal = 16.dp),
        ) {
            SongListHeader(state.list, find, stringResource(R.string.playlist_find_hint), listActions.onSort, listActions.filter)
            if (isTv) filterRow?.invoke()
        }
    }
    if (isDownloading || (filter != null && loaded.isJoiningTabs)) LinearProgressIndicator(modifier = Modifier.fillMaxWidth())

    CenteredListWidth(
        modifier = Modifier.weight(1f).windowInsetsPadding(WindowInsets.safeDrawing.only(sides)),
        // the filter row ends above the navigation bar and the keyboard
        contentPadding = if (filterRow == null || isTv) navigationBarPadding(extra = 16.dp) else PaddingValues(16.dp),
    ) { contentPadding ->
        LazyColumn(contentPadding = contentPadding, verticalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxSize()) {
            // one item, as the list stays at the item at its top, which would leave a new one above it out of sight
            item(key = "top") {
                if (filter == null) {
                    AboutPlaylist(loaded, state.isSaving, state.showSharedByPro, onSaveCopy)
                } else if (filter.isFiltering) {
                    SongFilterSummary(
                        filter = filter,
                        countText = pluralStringResource(R.plurals.playlist_filter_count, filter.totalCount, filter.shownCount, filter.totalCount),
                        onToggle = listActions.filter.onToggle,
                        onClear = find.onClear,
                    )
                }
            }
            if (state.songDetails == SongDetails.Failed) {
                item(key = "failed") {
                    ErrorCard(stringResource(R.string.shared_playlist_details_failed)) {
                        TextButton(onClick = listActions.onDownloadDetails) { Text(stringResource(R.string.generic_action_try_again)) }
                    }
                }
            }
            if (loaded.playlist.entries.isEmpty()) {
                item(key = "empty") { InfoCard(stringResource(R.string.shared_playlist_empty)) }
            } else if (filter != null && state.list.songs.isEmpty() && !isDownloading) {
                item(key = "no results") { InfoCard(stringResource(R.string.playlist_filter_no_results)) }
            }
            items(state.list.songs, key = { it.entry.entryId }) { song ->
                SongCard(song, locked = song.tab.tabId in loaded.lockedTabIds, plays = playsLabel(song, state.list.lastPlayed, state.list.timesPlayed), onTabClick)
            }
        }
    }
    if (!isTv) filterRow?.invoke()
}

/** What a shared playlist says about itself: its description, that it's read-only, and Save a copy (unless the user is a member) */
@Composable
private fun AboutPlaylist(loaded: SharedPlaylistUiState.Status.Loaded, isSaving: Boolean, showSharedByPro: Boolean, onSaveCopy: () -> Unit) {
    val playlist = loaded.playlist
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        if (playlist.description.isNotBlank()) {
            Text(text = playlist.description, style = MaterialTheme.typography.bodyLarge)
        }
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

/** A song of the playlist, with a lock if the user can't open it ([locked]) and what it says about its [plays] if it's sorted by them */
@Composable
private fun SongCard(song: PlaylistTab, locked: Boolean, plays: String?, onTabClick: (tabId: String) -> Unit) {
    val tab = song.tab
    Card(modifier = Modifier.fillMaxWidth().clickable(enabled = !locked) { onTabClick(tab.tabId) }) {
        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(12.dp)) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = tab.songName.ifBlank { stringResource(R.string.shared_playlist_unnamed_tab) },
                    style = MaterialTheme.typography.titleMedium,
                    color = if (locked) MaterialTheme.colorScheme.onSurfaceVariant else MaterialTheme.colorScheme.primary,
                )
                if (tab.artistName.isNotBlank()) {
                    Text(text = tab.artistName, style = MaterialTheme.typography.bodyMedium)
                }
                val detail = if (locked) stringResource(R.string.shared_playlist_locked_tab) else plays
                if (detail != null) {
                    Text(text = detail, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
            if (locked) {
                Icon(Icons.Default.Lock, contentDescription = null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
    }
}

/** The state of a shared playlist with [songs], as names and artists, for previews and tests */
internal fun sharedPlaylistForPreview(songs: List<Pair<String, String>>): SharedPlaylistUiState {
    val playlist = SharedPlaylist.Snapshot("Campfire songs", "Easy songs for the weekend", songs.mapIndexed { index, (name, artist) -> SharedPlaylist.Entry("$index", 0, name, artist) })
    val list = playlist.entries.mapIndexed { index, entry ->
        PlaylistTab(Tab(entry.tabId, songName = entry.songName, artistName = entry.artistName), PlaylistEntry(index + 1, 0, entry.tabId, null, null, dateAdded = 0, transpose = 0))
    }
    return SharedPlaylistUiState(SharedPlaylistUiState.Status.Loaded(playlist), SongListUiState(list, SortBy.PlaylistOrder, SortBy.forPlaylist(keepsPlayHistory = true)))
}

/** Preview of [SharedPlaylistScreen] with a loaded playlist */
@Composable @Preview
private fun SharedPlaylistScreenPreview() {
    AppTheme {
        SharedPlaylistScreen(sharedPlaylistForPreview(listOf("Wonderwall" to "Oasis", "Hallelujah" to "Leonard Cohen", "" to "")), SharedPlaylistListActions(), {}, {}, {}, {})
    }
}

/** Preview of [SharedPlaylistScreen] for a playlist that wasn't found */
@Composable @Preview
private fun SharedPlaylistScreenNotFoundPreview() {
    AppTheme {
        SharedPlaylistScreen(SharedPlaylistUiState(SharedPlaylistUiState.Status.NotFound), SharedPlaylistListActions(), {}, {}, {}, {})
    }
}
