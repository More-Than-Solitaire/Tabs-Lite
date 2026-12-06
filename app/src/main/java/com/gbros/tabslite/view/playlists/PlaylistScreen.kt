package com.gbros.tabslite.view.playlists

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.livedata.observeAsState
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.tooling.preview.Preview
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.LiveData
import androidx.lifecycle.MutableLiveData
import androidx.navigation.NavController
import androidx.navigation.NavGraphBuilder
import androidx.navigation.NavType
import androidx.navigation.compose.composable
import androidx.navigation.navArgument
import com.gbros.tabslite.R
import com.gbros.tabslite.data.AppDatabase
import com.gbros.tabslite.data.playlist.IDataPlaylistEntry
import com.gbros.tabslite.data.playlist.Playlist
import com.gbros.tabslite.data.tab.TabWithDataPlaylistEntry
import com.gbros.tabslite.ui.theme.AppTheme
import com.gbros.tabslite.viewmodel.PlaylistViewModel

private const val PLAYLIST_NAV_ARG = "playlistId"
private const val PLAYLIST_DETAIL_ROUTE_TEMPLATE = "playlist/%s"

fun NavController.navigateToPlaylistDetail(playlistId: Int) {
    navigate(PLAYLIST_DETAIL_ROUTE_TEMPLATE.format(playlistId.toString()))
}

fun NavGraphBuilder.playlistDetailScreen(
    onNavigateToTabByPlaylistEntryId: (Int) -> Unit,
    onNavigateToPlus: () -> Unit,
    onNavigateBack: () -> Unit
) {
    composable(
        route = PLAYLIST_DETAIL_ROUTE_TEMPLATE.format("{$PLAYLIST_NAV_ARG}"),
        arguments = listOf(navArgument(PLAYLIST_NAV_ARG) { type = NavType.IntType })
    ) { navBackStackEntry ->
        val playlistId = navBackStackEntry.arguments!!.getInt(PLAYLIST_NAV_ARG)
        val db = AppDatabase.getInstance(LocalContext.current)
        val viewModel: PlaylistViewModel = hiltViewModel<PlaylistViewModel, PlaylistViewModel.PlaylistViewModelFactory> { factory -> factory.create(playlistId, db.dataAccess()) }

        PlaylistScreen(
            viewState = viewModel,
            titleChanged = viewModel::titleChanged,
            descriptionChanged = viewModel::descriptionChanged,
            entryMoved = viewModel::reorderPlaylistEntry,
            entryRemoved = viewModel::entryRemoved,
            playlistDeleted = viewModel::playlistDeleted,
            sharePlaylist = viewModel::share,
            stopSharing = viewModel::stopSharing,
            dismissShareError = viewModel::dismissShareError,
            navigateToPlus = onNavigateToPlus,
            navigateToTabByPlaylistEntryId = onNavigateToTabByPlaylistEntryId,
            navigateBack = onNavigateBack
        )
    }
}

@Composable
fun PlaylistScreen(
    viewState: IPlaylistViewState,
    titleChanged: (newTitle: String) -> Unit,
    descriptionChanged: (newDescription: String) -> Unit,
    entryMoved: (fromIndex: Int, toIndex: Int) -> Unit,
    entryRemoved: (entry: IDataPlaylistEntry) -> Unit,
    playlistDeleted: () -> Unit,
    sharePlaylist: (onShared: (link: String) -> Unit) -> Unit,
    stopSharing: () -> Unit,
    dismissShareError: () -> Unit,
    navigateToPlus: () -> Unit,
    navigateToTabByPlaylistEntryId: (Int) -> Unit,
    navigateBack: () -> Unit
) {
    var deletePlaylistConfirmationDialogShowing by remember { mutableStateOf(false) }
    var shareDialogShowing by remember { mutableStateOf(false) }
    val focusManager = LocalFocusManager.current
    val context = LocalContext.current
    val title = viewState.title.observeAsState("").value
    val isPlus = viewState.isPlus.observeAsState(false).value
    val shareLink = viewState.shareLink.observeAsState().value
    val isUpdatingShare = viewState.isUpdatingShare.observeAsState(false).value
    val shareError = viewState.shareError.observeAsState().value

    Column(
        modifier = Modifier
    ) {
        PlaylistHeader(
            title = viewState.title,
            description = viewState.description,
            titleChanged = titleChanged,
            descriptionChanged = descriptionChanged,
            navigateBack = navigateBack,
            deletePlaylist = {
                deletePlaylistConfirmationDialogShowing = true
            },
            sharePlaylist = {
                focusManager.clearFocus()  // saves an edited title or description first
                when {
                    !isPlus -> navigateToPlus()
                    shareLink != null -> shareDialogShowing = true
                    else -> sharePlaylist { link -> sendPlaylistLink(context, link, title) }
                }
            }
        )

        if (isUpdatingShare) {
            LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
        }

        PlaylistSongList(
            songs = viewState.songs.observeAsState(listOf()).value,
            navigateToTabByPlaylistEntryId = {entryId ->
                focusManager.clearFocus()  // this will trigger saving the playlist title and description if changed
                navigateToTabByPlaylistEntryId(entryId)
            },
            onReorder = entryMoved,
            onRemove = entryRemoved
        )
    }

    if (deletePlaylistConfirmationDialogShowing) {
        DeletePlaylistConfirmationDialog(
            onConfirm = { deletePlaylistConfirmationDialogShowing = false; playlistDeleted(); navigateBack() },
            onDismiss = { deletePlaylistConfirmationDialogShowing = false }
        )
    }

    if (shareDialogShowing && shareLink != null) {
        SharePlaylistDialog(
            link = shareLink,
            isBusy = isUpdatingShare,
            onSendLink = { shareDialogShowing = false; sendPlaylistLink(context, shareLink, title) },
            onStopSharing = { shareDialogShowing = false; stopSharing() },
            onDismiss = { shareDialogShowing = false },
        )
    }

    if (shareError != null) {
        AlertDialog(
            onDismissRequest = dismissShareError,
            title = { Text(stringResource(R.string.error)) },
            text = { Text(shareError) },
            confirmButton = { TextButton(onClick = dismissShareError) { Text(stringResource(R.string.generic_action_close)) } },
        )
    }

    BackHandler {
        navigateBack()
    }
}

@Composable @Preview
private fun PlaylistViewPreview() {
    AppTheme {
        val playlistForTest = MutableLiveData(Playlist(1, true, "My amazing playlist 1.0.1", 12345, 12345, "The playlist that I'm going to use to test this playlist entry item thing with lots of text."))

        val playlistState = PlaylistViewStateForTest(
            title = MutableLiveData("Playlist title"),
            description = MutableLiveData("Playlist description"),
            songs = MutableLiveData(createListOfTabWithPlaylistEntry(3)),
            isPlus = MutableLiveData(true),
            shareLink = MutableLiveData(null),
            isUpdatingShare = MutableLiveData(false),
            shareError = MutableLiveData(null)
        )

        PlaylistScreen(
            viewState = playlistState,
            navigateToTabByPlaylistEntryId = {},
            titleChanged = {},
            descriptionChanged = {},
            entryMoved = {_, _ -> },
            entryRemoved = {},
            navigateBack = {},
            playlistDeleted = {},
            sharePlaylist = {},
            stopSharing = {},
            dismissShareError = {},
            navigateToPlus = {}
        )
    }
}

private class PlaylistViewStateForTest(
    override val title: LiveData<String>,
    override val description: LiveData<String>,
    override val songs: LiveData<List<TabWithDataPlaylistEntry>>,
    override val isPlus: LiveData<Boolean>,
    override val shareLink: LiveData<String?>,
    override val isUpdatingShare: LiveData<Boolean>,
    override val shareError: LiveData<String?>,
) : IPlaylistViewState

private fun createListOfTabWithPlaylistEntry(size: Int): List<TabWithDataPlaylistEntry> {
    val listOfEntries = mutableListOf<TabWithDataPlaylistEntry>()
    for (id in 0..size) {
        listOfEntries.add(
            TabWithDataPlaylistEntry(entryId = id, playlistId = 1, tabId = (id * 20).toString(), nextEntryId = if(id<size) id+1 else null,
            prevEntryId = if(id>0) id-1 else null, dateAdded = 0, songId = "12", songName = "Song $id", artistName ="Artist name",
            isVerified = false, versionsCount = 4, type = "Chords", part = "part", version = 2, votes = 0,
            rating = 0.0, date = 0, status = "", tabAccessType = "public",
            tonalityName = "D", versionDescription = "version desc", recommended = arrayListOf(),
            playlistUserCreated = false, playlistTitle = "playlist title", playlistDateCreated = 0, playlistDescription = "playlist desc",
            playlistDateModified = 0)
        )
    }

    return listOfEntries
}
