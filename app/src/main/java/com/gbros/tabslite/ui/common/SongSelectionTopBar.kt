package com.gbros.tabslite.ui.common

import androidx.compose.runtime.saveable.rememberSaveable
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.res.vectorResource
import androidx.compose.ui.tooling.preview.Preview
import com.gbros.tabslite.R
import com.gbros.tabslite.data.playlist.Playlist
import com.gbros.tabslite.ui.theme.AppTheme

/**
 * The bar shown over the top of a song list while songs are picked: how many are picked, a button
 * to stop picking, and a button to add them to a playlist. The back button also stops picking.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SongSelectionTopBar(
    selection: SongSelectionUiState,
    onClear: () -> Unit,
    onChooseTarget: (Playlist) -> Unit,
    onCreateTarget: (title: String, description: String) -> Unit,
    onAddToPlaylist: () -> Unit,
    modifier: Modifier = Modifier,
    windowInsets: WindowInsets = TopAppBarDefaults.windowInsets,
) {
    var showAddToPlaylistDialog by rememberSaveable { mutableStateOf(false) }

    TopAppBar(
        modifier = modifier,
        windowInsets = windowInsets,
        colors = TopAppBarDefaults.topAppBarColors(containerColor = MaterialTheme.colorScheme.secondaryContainer),
        navigationIcon = {
            IconButton(onClick = onClear) {
                Icon(Icons.Default.Close, stringResource(R.string.song_selection_action_clear))
            }
        },
        title = {
            val count = selection.selectedEntryIds.size
            Text(pluralStringResource(R.plurals.song_selection_count, count, count))
        },
        actions = {
            IconButton(onClick = { showAddToPlaylistDialog = true }) {
                Icon(ImageVector.vectorResource(R.drawable.ic_playlist_add), stringResource(R.string.title_add_to_playlist_dialog))
            }
        },
    )

    if (showAddToPlaylistDialog) {
        AddToPlaylistDialog(
            playlists = selection.playlists,
            selectedPlaylistDropdownText = selection.targetPlaylist?.title,
            onSelectionChange = onChooseTarget,
            confirmButtonEnabled = selection.targetPlaylist != null,
            onCreatePlaylist = onCreateTarget,
            onConfirm = {
                showAddToPlaylistDialog = false
                onAddToPlaylist()
            },
            onDismiss = { showAddToPlaylistDialog = false },
        )
    }

    BackHandler(onBack = onClear)
}

@Composable @Preview
private fun SongSelectionTopBarPreview() {
    AppTheme {
        SongSelectionTopBar(
            selection = SongSelectionUiState(selectedEntryIds = setOf(1, 2, 3)),
            onClear = {},
            onChooseTarget = {},
            onCreateTarget = { _, _ -> },
            onAddToPlaylist = {},
        )
    }
}
