package com.gbros.tabslite.ui.home

import androidx.compose.runtime.LaunchedEffect
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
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
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import com.gbros.tabslite.R
import com.gbros.tabslite.data.playlist.Playlist
import com.gbros.tabslite.ui.theme.AppTheme
import com.gbros.tabslite.ui.common.ClearFocusWhenKeyboardCloses
import com.gbros.tabslite.ui.common.CreatePlaylistDialog
import com.gbros.tabslite.ui.common.InfoCard
import com.gbros.tabslite.ui.common.PlaylistList

@Composable
fun PlaylistListView(
    /**
     * The playlists to show: all of them, or the ones that match [query]
     */
    playlists: List<Playlist>,
    sharedSyncIds: Set<String>,
    sharedWithPeopleSyncIds: Set<String> = emptySet(),
    /**
     * How many playlists the user has, whether they match the search or not. The search field only
     * shows once there are playlists to search.
     */
    playlistCount: Int = playlists.size,
    query: String = "",
    onQueryChange: (query: String) -> Unit = {},
    onCreatePlaylist: (title: String, description: String) -> Unit,
    navigateToPlaylistById: (id: Int) -> Unit
) {
    var showCreatePlaylistDialog by rememberSaveable { mutableStateOf(false) }
    // what the field shows is kept here, so typing never waits on the ViewModel
    var searchText by rememberSaveable { mutableStateOf(query) }
    // the text outlives the app being closed in the background, but the ViewModel's query doesn't
    LaunchedEffect(Unit) { if (searchText != query) onQueryChange(searchText) }

    Box(modifier = Modifier.fillMaxSize()) {
        Column(modifier = Modifier.fillMaxSize()) {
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
                PlaylistList(playlists = playlists, sharedSyncIds = sharedSyncIds, sharedWithPeopleSyncIds = sharedWithPeopleSyncIds, navigateToPlaylistById = navigateToPlaylistById)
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
            Icon(imageVector = Icons.Default.Add, contentDescription = "Create Playlist")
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

@Composable @Preview
private fun PlaylistPagePreview() {
    val playlistForTest = Playlist(0, true, "Playlist Title", 0, 0, "Playlist description")
    AppTheme {
        PlaylistListView(
            playlists =
                listOf(
                    playlistForTest,
                    playlistForTest.copy(playlistId = 1),
                    playlistForTest.copy(playlistId = 2),
                    playlistForTest.copy(playlistId = 3)
                ),
            sharedSyncIds = setOf(),
            onCreatePlaylist = { _, _ -> },
            navigateToPlaylistById = {}
        )
    }
}
