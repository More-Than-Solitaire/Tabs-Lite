package com.gbros.tabslite.ui.common

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.ListItem
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.res.vectorResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import com.gbros.tabslite.R
import com.gbros.tabslite.data.playlist.Playlist
import com.gbros.tabslite.ui.theme.AppTheme

/** How tall the list of playlists gets before it scrolls */
private val MAX_LIST_HEIGHT = 360.dp

/**
 * Asks which of [playlists] to add to, in the order given: tapping one calls [onPlaylistPicked]. A playlist made
 * here with [onCreatePlaylist] then shows in the list.
 */
@Composable
fun AddToPlaylistDialog(
    playlists: List<Playlist>,
    onPlaylistPicked: (Playlist) -> Unit,
    onCreatePlaylist: (title: String, description: String) -> Unit,
    onDismiss: () -> Unit,
) {
    var showCreatePlaylistDialog by rememberSaveable { mutableStateOf(false) }

    AlertDialog(
        title = { Text(text = stringResource(id = R.string.title_add_to_playlist_dialog)) },
        text = {
            LazyColumn(modifier = Modifier.heightIn(max = MAX_LIST_HEIGHT)) {
                item {
                    PlaylistRow(
                        title = stringResource(R.string.app_action_description_create_playlist),
                        icon = Icons.Default.Add,
                        onClick = { showCreatePlaylistDialog = true },
                    )
                    if (playlists.isNotEmpty()) HorizontalDivider()
                }
                items(playlists) { playlist ->
                    PlaylistRow(
                        title = playlist.title,
                        icon = ImageVector.vectorResource(R.drawable.ic_playlist_play),
                        onClick = { onPlaylistPicked(playlist) },
                    )
                }
            }
        },
        onDismissRequest = onDismiss,
        confirmButton = {
            TextButton(onClick = onDismiss) { Text(stringResource(R.string.generic_action_cancel)) }
        },
    )

    if (showCreatePlaylistDialog) {
        CreatePlaylistDialog(
            onConfirm = { title, description ->
                onCreatePlaylist(title, description)
                showCreatePlaylistDialog = false
            },
            onDismiss = { showCreatePlaylistDialog = false })
    }
}

/** A row of the dialog, tapped to pick what it names */
@Composable
private fun PlaylistRow(title: String, icon: ImageVector, onClick: () -> Unit) {
    ListItem(
        headlineContent = { Text(title, maxLines = 2, overflow = TextOverflow.Ellipsis) },
        leadingContent = { Icon(icon, contentDescription = null, tint = MaterialTheme.colorScheme.primary) },
        colors = ListItemDefaults.colors(containerColor = Color.Transparent),
        modifier = Modifier.clickable(role = Role.Button, onClick = onClick),
    )
}

/** Preview of [AddToPlaylistDialog] with a few playlists */
@Composable @Preview
private fun AddToPlaylistDialogPreview() {
    AppTheme {
        AddToPlaylistDialog(
            playlists = listOf("Sunday set", "Campfire", "Practice").mapIndexed { i, title -> Playlist(i + 1, true, title, 12345, 12345, "") },
            onPlaylistPicked = { },
            onCreatePlaylist = { _, _ -> },
            onDismiss = { },
        )
    }
}
