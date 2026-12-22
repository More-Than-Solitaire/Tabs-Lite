package com.gbros.tabslite.ui.home

import androidx.compose.runtime.LaunchedEffect
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Clear
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import com.gbros.tabslite.R
import com.gbros.tabslite.data.playlist.Playlist
import com.gbros.tabslite.ui.common.CenteredListWidth
import com.gbros.tabslite.ui.common.ClearFocusWhenKeyboardCloses
import com.gbros.tabslite.ui.common.CreatePlaylistDialog
import com.gbros.tabslite.ui.common.InfoCard
import com.gbros.tabslite.ui.theme.AppTheme

/** The home screen's Playlists page: the user's playlists, and a button to create one */
@Composable
fun PlaylistListView(
    /** The playlists to show: all of them, or the ones that match [query] */
    playlists: List<Playlist>,
    /** Sync IDs of the playlists shared with a link */
    sharedSyncIds: Set<String>,
    /** Sync IDs of the playlists shared with people */
    sharedWithPeopleSyncIds: Set<String> = emptySet(),
    /**
     * How many playlists the user has, whether they match the search or not. The search field only
     * shows once there are playlists to search.
     */
    playlistCount: Int = playlists.size,
    /** The text the playlists are filtered by */
    query: String = "",
    /** The user changed the search text */
    onQueryChange: (query: String) -> Unit = {},
    /** Creates a playlist from the create dialog */
    onCreatePlaylist: (title: String, description: String) -> Unit,
    /** Opens a playlist */
    onNavigateToPlaylist: (playlistId: Int) -> Unit
) {
    var showCreatePlaylistDialog by rememberSaveable { mutableStateOf(false) }
    // what the field shows is kept here, so typing never waits on the ViewModel
    var searchText by rememberSaveable { mutableStateOf(query) }
    // the text outlives the app being closed in the background, but the ViewModel's query doesn't
    LaunchedEffect(Unit) { if (searchText != query) onQueryChange(searchText) }

    Box(modifier = Modifier.fillMaxSize()) {
        // Beside the tabs in landscape the page starts at the top of the screen, so the search field went under the
        // status bar (ANDROID-6Z); above them (portrait) the screen has already taken the status bar, so this adds nothing
        Column(modifier = Modifier.fillMaxSize().windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Top))) {
            if (playlistCount > 0 || searchText.isNotEmpty()) {
                // closing the keyboard is done searching: the field lets go of focus and keeps filtering
                var searchFocused by remember { mutableStateOf(false) }
                ClearFocusWhenKeyboardCloses(focused = searchFocused)
                OutlinedTextField(
                    value = searchText,
                    onValueChange = { searchText = it; onQueryChange(it) },
                    singleLine = true,
                    label = { Text(stringResource(R.string.playlist_search_label)) },
                    leadingIcon = { Icon(Icons.Default.Search, contentDescription = null) },
                    trailingIcon = if (searchText.isNotEmpty()) {
                        {
                            IconButton(onClick = { searchText = ""; onQueryChange("") }) {
                                Icon(Icons.Default.Clear, contentDescription = stringResource(R.string.generic_action_clear))
                            }
                        }
                    } else null,
                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 8.dp, vertical = 4.dp)
                        .onFocusChanged { searchFocused = it.isFocused },
                )
            }

            if (playlists.isEmpty() && playlistCount > 0) {
                Box(
                    contentAlignment = Alignment.Center,
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(all = 16.dp)
                ) {
                    InfoCard(text = stringResource(R.string.playlist_search_no_results))
                }
            } else {
                PlaylistList(playlists, sharedSyncIds, sharedWithPeopleSyncIds, onNavigateToPlaylist)
            }
        }

        FloatingActionButton(
            onClick = {
                showCreatePlaylistDialog = true
            },
            modifier = Modifier
                .padding(16.dp)
                .align(Alignment.BottomEnd)
                .navigationBarsPadding()
        ) {
            Icon(imageVector = Icons.Default.Add, contentDescription = stringResource(R.string.playlists_action_create_description))
        }
    }

    if (showCreatePlaylistDialog) {
        CreatePlaylistDialog(
            onConfirm = { newPlaylistTitle, newPlaylistDescription ->
                onCreatePlaylist(newPlaylistTitle, newPlaylistDescription)
                showCreatePlaylistDialog = false
            },
            onDismiss = { showCreatePlaylistDialog = false }
        )
    }
}

/** The list of [playlists], or a message if it's empty */
@Composable
private fun PlaylistList(
    playlists: List<Playlist>,
    sharedSyncIds: Set<String>,
    sharedWithPeopleSyncIds: Set<String>,
    onNavigateToPlaylist: (playlistId: Int) -> Unit,
) {
    if (playlists.isEmpty()) {
        Box(
            contentAlignment = Alignment.Center,
            modifier = Modifier
                .fillMaxSize()
                .padding(all = 16.dp)
        ) {
            InfoCard(text = stringResource(R.string.playlists_empty_description))
        }
    } else {
        CenteredListWidth { padding ->
            LazyColumn(
                verticalArrangement = Arrangement.spacedBy(4.dp),
                contentPadding = padding,
            ) {
                item {
                    Spacer(modifier = Modifier.height(height = 6.dp))
                }
                items(playlists, key = { it.playlistId }) { playlist ->
                    PlaylistListItem(
                        playlist = playlist,
                        isShared = playlist.syncId in sharedSyncIds,
                        isSharedWithPeople = playlist.syncId in sharedWithPeopleSyncIds,
                    ) {
                        onNavigateToPlaylist(playlist.playlistId)
                    }
                }
                item {
                    // so the last playlist can scroll clear of the 56dp + button and the 16dp around it
                    Spacer(modifier = Modifier.height(height = 88.dp))
                    Spacer(modifier = Modifier.windowInsetsPadding(WindowInsets(
                        bottom = WindowInsets.safeDrawing.getBottom(LocalDensity.current)
                    )))
                }
            }
        }
    }
}

/** Preview of [PlaylistListView] with playlists */
@Composable @Preview
private fun PlaylistListViewPreview() {
    val playlist = Playlist(1, true, "My amazing playlist 1.0.1", 12345, 12345, "The playlist that I'm going to use to test this playlist entry item thing with lots of text.")
    AppTheme {
        PlaylistListView(
            playlists = (1..4).map { id -> playlist.copy(playlistId = id) },  // the list is keyed by ID
            sharedSyncIds = setOf(playlist.syncId),
            onCreatePlaylist = { _, _ -> },
            onNavigateToPlaylist = {}
        )
    }
}

/** Preview of [PlaylistListView] without playlists */
@Composable @Preview
private fun NoPlaylistsPreview() {
    AppTheme {
        PlaylistListView(playlists = emptyList(), sharedSyncIds = emptySet(), onCreatePlaylist = { _, _ -> }, onNavigateToPlaylist = {})
    }
}
