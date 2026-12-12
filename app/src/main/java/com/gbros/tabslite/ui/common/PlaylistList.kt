package com.gbros.tabslite.ui.common

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import com.gbros.tabslite.R
import com.gbros.tabslite.data.playlist.Playlist
import com.gbros.tabslite.ui.theme.AppTheme

@Composable
fun PlaylistList(
    modifier: Modifier = Modifier,
    playlists: List<Playlist>,
    sharedSyncIds: Set<String>,
    sharedWithPeopleSyncIds: Set<String> = emptySet(),
    navigateToPlaylistById: (Int) -> Unit,
    verticalArrangement: Arrangement.Vertical = Arrangement.spacedBy(4.dp),
) {
    val shared = sharedSyncIds

    if (playlists.isEmpty()) {
        // no playlists
        Box(
            contentAlignment = Alignment.Center,
            modifier = Modifier
                .fillMaxSize()
                .padding(all = 16.dp)
        ) {
            InfoCard(text = stringResource(R.string.playlist_list_empty))
        }
    } else {

        CenteredListWidth { padding ->
            LazyColumn(
                verticalArrangement = verticalArrangement,
                contentPadding = padding,
                modifier = modifier
            ) {
                item {
                    Spacer(modifier = Modifier.height(height = 6.dp))
                    Spacer(modifier = Modifier.windowInsetsPadding(WindowInsets(
                        top = WindowInsets.safeDrawing.getTop(LocalDensity.current)
                    )))
                }
                items(playlists, key = { it.playlistId }) { playlist ->
                    PlaylistListItem(playlist = playlist, isShared = playlist.syncId in shared, isSharedWithPeople = playlist.syncId in sharedWithPeopleSyncIds) {
                        navigateToPlaylistById(playlist.playlistId)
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
private fun PlaylistListPreview() {
    val playlistForTest = Playlist(1, true, "My amazing playlist 1.0.1", 12345, 12345, "The playlist that I'm going to use to test this playlist entry item thing with lots of text.")
    // distinct IDs, since the list is keyed by them
    val list = (1..5).map { id -> playlistForTest.copy(playlistId = id) }

    AppTheme {
        PlaylistList(playlists = list, sharedSyncIds = setOf(playlistForTest.syncId), navigateToPlaylistById = {})
    }
}
