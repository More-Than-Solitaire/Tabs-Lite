package com.gbros.tabslite.ui.common

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.selection.triStateToggleable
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
import androidx.compose.material3.TriStateCheckbox
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.Saver
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.res.vectorResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.state.ToggleableState
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import com.gbros.tabslite.R
import com.gbros.tabslite.data.playlist.Playlist
import com.gbros.tabslite.ui.theme.AppTheme
import kotlin.math.abs

/** How tall the list of playlists gets before it scrolls */
private val MAX_LIST_HEIGHT = 360.dp

/**
 * The user's playlists with a check mark at each that has the song (or a dash, if only some of the picked songs are in it), to
 * tick and untick. Done calls [onChange] with the playlists to add to and to remove from, if any changed. A playlist made here
 * with [onCreatePlaylist] shows in the list once it's stored, ticked.
 */
@Composable
fun PlaylistChecklistDialog(
    checklist: PlaylistChecklistUiState,
    onChange: (add: List<Playlist>, remove: List<Playlist>) -> Unit,
    onCreatePlaylist: (title: String, description: String) -> Unit,
    onDismiss: () -> Unit,
) {
    /** The playlists the user ticked and unticked, by ID; one left or put back as it was isn't in it */
    var changes by rememberSaveable(stateSaver = CHANGES_SAVER) { mutableStateOf(emptyMap()) }
    var showCreatePlaylistDialog by rememberSaveable { mutableStateOf(false) }
    // the IDs of the playlists there were before the user made one here, until it's in the list
    var knownBeforeCreating by rememberSaveable { mutableStateOf<IntArray?>(null) }

    LaunchedEffect(checklist.playlists, knownBeforeCreating) {
        val known = knownBeforeCreating ?: return@LaunchedEffect
        val created = checklist.playlists.firstOrNull { it.playlistId !in known } ?: return@LaunchedEffect
        changes = changes + (created.playlistId to true)
        knownBeforeCreating = null
    }

    AlertDialog(
        title = { Text(text = stringResource(id = R.string.title_add_to_playlist_dialog)) },
        text = {
            LazyColumn(modifier = Modifier.heightIn(max = MAX_LIST_HEIGHT)) {
                item {
                    ListItem(
                        headlineContent = { Text(stringResource(R.string.app_action_description_create_playlist)) },
                        leadingContent = {
                            // as wide as a check box, so the titles line up
                            Box(Modifier.size(48.dp), contentAlignment = Alignment.Center) {
                                Icon(Icons.Default.Add, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                            }
                        },
                        colors = ListItemDefaults.colors(containerColor = Color.Transparent),
                        modifier = Modifier.clickable(role = Role.Button) { showCreatePlaylistDialog = true },
                    )
                    if (checklist.playlists.isNotEmpty()) HorizontalDivider()
                }
                items(checklist.playlists, key = { it.playlistId }) { playlist ->
                    val id = playlist.playlistId
                    val initial = when (id) {
                        in checklist.withAll -> ToggleableState.On
                        in checklist.withSome -> ToggleableState.Indeterminate
                        else -> ToggleableState.Off
                    }
                    ChecklistRow(
                        title = playlist.title,
                        state = changes[id]?.let(::ToggleableState) ?: initial,
                        onClick = { changes = changes.toggled(id, initial) },
                    )
                }
            }
        },
        onDismissRequest = onDismiss,
        confirmButton = {
            TextButton(onClick = {
                onDismiss()
                val (add, remove) = checklist.playlists.filter { it.playlistId in changes }.partition { changes[it.playlistId] == true }
                if (add.isNotEmpty() || remove.isNotEmpty()) onChange(add, remove)
            }) { Text(stringResource(R.string.generic_action_done)) }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text(stringResource(R.string.generic_action_cancel)) }
        },
    )

    if (showCreatePlaylistDialog) {
        CreatePlaylistDialog(
            onConfirm = { title, description ->
                knownBeforeCreating = checklist.playlists.map { it.playlistId }.toIntArray()
                onCreatePlaylist(title, description)
                showCreatePlaylistDialog = false
            },
            onDismiss = { showCreatePlaylistDialog = false })
    }
}

/** Keeps the changed ticks through a rotation, as the playlists' or tags' IDs, negative for an unticked one (their IDs are above 0) */
internal val CHANGES_SAVER = Saver<Map<Int, Boolean>, IntArray>(
    save = { changes -> changes.map { (id, ticked) -> if (ticked) id else -id }.toIntArray() },
    restore = { saved -> saved.associate { abs(it) to (it > 0) } },
)

/** These changes after a tap on the playlist or tag [id], which was [initial] before any: a dash goes to ticked, unticked and back to the dash */
internal fun Map<Int, Boolean>.toggled(id: Int, initial: ToggleableState): Map<Int, Boolean> = when (initial) {
    ToggleableState.Indeterminate -> when (this[id]) {
        null -> this + (id to true)
        true -> this + (id to false)
        false -> this - id
    }
    else -> if (id in this) this - id else this + (id to (initial == ToggleableState.Off))
}

/** A playlist or tag with its check mark, which a tap anywhere on the row changes */
@Composable
internal fun ChecklistRow(title: String, state: ToggleableState, onClick: () -> Unit) {
    val someText = stringResource(R.string.song_playlists_some)
    ListItem(
        headlineContent = { Text(title, maxLines = 2, overflow = TextOverflow.Ellipsis) },
        leadingContent = { Box(Modifier.size(48.dp), contentAlignment = Alignment.Center) { TriStateCheckbox(state, onClick = null) } },
        colors = ListItemDefaults.colors(containerColor = Color.Transparent),
        modifier = Modifier
            .triStateToggleable(state, role = Role.Checkbox, onClick = onClick)
            .semantics { if (state == ToggleableState.Indeterminate) stateDescription = someText },
    )
}

/** Preview of [PlaylistChecklistDialog] for several songs, with a playlist in each state */
@Composable @Preview
private fun PlaylistChecklistDialogPreview() {
    AppTheme {
        PlaylistChecklistDialog(
            checklist = PlaylistChecklistUiState(
                playlists = listOf("Sunday set", "Campfire", "Practice").mapIndexed { i, title -> Playlist(i + 1, true, title, 12345, 12345, "") },
                withAll = setOf(1),
                withSome = setOf(2),
            ),
            onChange = { _, _ -> },
            onCreatePlaylist = { _, _ -> },
            onDismiss = { },
        )
    }
}
