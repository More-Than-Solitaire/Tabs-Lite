package com.gbros.tabslite.ui.home

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import com.gbros.tabslite.data.playlist.Playlist
import com.gbros.tabslite.ui.theme.AppTheme
import com.gbros.tabslite.ui.common.CreatePlaylistDialog
import com.gbros.tabslite.ui.common.PlaylistList

@Composable
fun PlaylistListView(
    playlists: List<Playlist>,
    sharedSyncIds: Set<String>,
    sharedWithPeopleSyncIds: Set<String> = emptySet(),
    onCreatePlaylist: (title: String, description: String) -> Unit,
    navigateToPlaylistById: (id: Int) -> Unit
) {
    var showCreatePlaylistDialog by rememberSaveable { mutableStateOf(false) }

    Box(modifier = Modifier.fillMaxSize()) {
        PlaylistList(playlists = playlists, sharedSyncIds = sharedSyncIds, sharedWithPeopleSyncIds = sharedWithPeopleSyncIds, navigateToPlaylistById = navigateToPlaylistById)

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
                    playlistForTest,
                    playlistForTest,
                    playlistForTest
                ),
            sharedSyncIds = setOf(),
            onCreatePlaylist = { _, _ -> },
            navigateToPlaylistById = {}
        )
    }
}