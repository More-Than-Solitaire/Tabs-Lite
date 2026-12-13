package com.gbros.tabslite.ui.home

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import com.gbros.tabslite.R
import com.gbros.tabslite.data.playlist.Playlist
import com.gbros.tabslite.ui.common.CenteredListWidth
import com.gbros.tabslite.ui.common.CreatePlaylistDialog
import com.gbros.tabslite.ui.common.InfoCard
import com.gbros.tabslite.ui.theme.AppTheme

/**
 * The home screen's Playlists page: the user's playlists, and a button to create one
 */
@Composable
fun PlaylistListView(
    playlists: List<Playlist>,
    sharedSyncIds: Set<String>,
    sharedWithPeopleSyncIds: Set<String> = emptySet(),
    onCreatePlaylist: (title: String, description: String) -> Unit,
    onNavigateToPlaylist: (playlistId: Int) -> Unit
) {
    var showCreatePlaylistDialog by remember { mutableStateOf(false) }

    Box(modifier = Modifier.fillMaxSize()) {
        PlaylistList(playlists, sharedSyncIds, sharedWithPeopleSyncIds, onNavigateToPlaylist)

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
                    Spacer(modifier = Modifier.windowInsetsPadding(WindowInsets(
                        top = WindowInsets.safeDrawing.getTop(LocalDensity.current)
                    )))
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
                    Spacer(modifier = Modifier.height(height = 24.dp))
                    Spacer(modifier = Modifier.windowInsetsPadding(WindowInsets(
                        bottom = WindowInsets.safeDrawing.getBottom(LocalDensity.current)
                    )))
                }
            }
        }
    }
}

@Composable @Preview
private fun PlaylistListViewPreview() {
    val playlist = Playlist(1, true, "My amazing playlist 1.0.1", 12345, 12345, "The playlist that I'm going to use to test this playlist entry item thing with lots of text.")
    AppTheme {
        PlaylistListView(
            playlists = listOf(playlist, playlist, playlist, playlist),
            sharedSyncIds = setOf(playlist.syncId),
            onCreatePlaylist = { _, _ -> },
            onNavigateToPlaylist = {}
        )
    }
}

@Composable @Preview
private fun NoPlaylistsPreview() {
    AppTheme {
        PlaylistListView(playlists = emptyList(), sharedSyncIds = emptySet(), onCreatePlaylist = { _, _ -> }, onNavigateToPlaylist = {})
    }
}
