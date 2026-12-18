package com.gbros.tabslite.ui.common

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
 * What a screen whose songs can be picked (see [SongSelection]) does with them, passed through the
 * screen as one value
 */
class SongSelectionActions(
    /** Pick or unpick the song in a playlist entry */
    val onToggleSong: (entryId: Int) -> Unit = {},
    /** Stop picking songs */
    val onClear: () -> Unit = {},
    /** Choose the playlist the picked songs will be added to */
    val onChooseTarget: (Playlist) -> Unit = {},
    /** Create a playlist and choose it for the picked songs */
    val onCreateTarget: (title: String, description: String) -> Unit = { _, _ -> },
    /** Add the picked songs to the chosen playlist */
    val onAddToPlaylist: () -> Unit = {},
)

/**
 * The bar over the top of a song list while songs are picked: how many, a button to stop picking (as Back does),
 * and a button that calls [onAddToPlaylistClick] to add them to a playlist.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SongSelectionTopBar(
    selection: SongSelectionUiState,
    actions: SongSelectionActions,
    onAddToPlaylistClick: () -> Unit,
    modifier: Modifier = Modifier,
    windowInsets: WindowInsets = TopAppBarDefaults.windowInsets,
) {
    TopAppBar(
        modifier = modifier,
        windowInsets = windowInsets,
        colors = TopAppBarDefaults.topAppBarColors(containerColor = MaterialTheme.colorScheme.secondaryContainer),
        navigationIcon = {
            IconButton(onClick = actions.onClear) {
                Icon(Icons.Default.Close, stringResource(R.string.song_selection_action_clear))
            }
        },
        title = {
            val count = selection.selectedEntryIds.size
            Text(pluralStringResource(R.plurals.song_selection_count, count, count))
        },
        actions = {
            IconButton(onClick = onAddToPlaylistClick) {
                Icon(ImageVector.vectorResource(R.drawable.ic_playlist_add), stringResource(R.string.title_add_to_playlist_dialog))
            }
        },
    )

    BackHandler(onBack = actions.onClear)
}

/**
 * The dialog that asks which playlist to add the picked songs to. Place it where it stays when the
 * layout changes, so rotating keeps it and what was typed in it.
 */
@Composable
fun SongSelectionAddDialog(selection: SongSelectionUiState, actions: SongSelectionActions, onDismiss: () -> Unit) {
    AddToPlaylistDialog(
        playlists = selection.playlists,
        selectedPlaylistDropdownText = selection.targetPlaylist?.title,
        onSelectionChange = actions.onChooseTarget,
        confirmButtonEnabled = selection.targetPlaylist != null,
        onCreatePlaylist = actions.onCreateTarget,
        onConfirm = {
            onDismiss()
            actions.onAddToPlaylist()
        },
        onDismiss = onDismiss,
    )
}

/** Preview of [SongSelectionTopBar] with three songs picked */
@Composable @Preview
private fun SongSelectionTopBarPreview() {
    AppTheme {
        SongSelectionTopBar(
            selection = SongSelectionUiState(selectedEntryIds = setOf(1, 2, 3)),
            actions = SongSelectionActions(),
            onAddToPlaylistClick = {},
        )
    }
}
