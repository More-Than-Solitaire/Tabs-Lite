package com.gbros.tabslite.ui.common

import androidx.compose.material.icons.automirrored.filled.Label
import android.view.KeyEvent.KEYCODE_A
import android.view.KeyEvent.KEYCODE_ESCAPE
import android.view.KeyEvent.KEYCODE_FORWARD_DEL
import android.view.KeyEvent.META_CTRL_ON
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.FavoriteBorder
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.key
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.res.vectorResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.Preview
import com.gbros.tabslite.R
import com.gbros.tabslite.data.playlist.PlaylistTab
import com.gbros.tabslite.utilities.KeyModifiers
import com.gbros.tabslite.utilities.OnKeyboardShortcut
import com.gbros.tabslite.utilities.ProvideKeyboardShortcutHelp
import com.gbros.tabslite.utilities.ShortcutHelp
import com.gbros.tabslite.utilities.ShortcutHelpGroup
import com.gbros.tabslite.utilities.handleShortcut
import com.gbros.tabslite.utilities.modifiers
import com.gbros.tabslite.ui.theme.AppTheme

/**
 * The bar over the top of a song list while songs are picked: how many, a button to stop picking (as Back does), and what
 * can be done with them. [onOpenDialog] opens one of the [SongSelectionDialogs]; the button that removes the songs reads [removeLabel].
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SongSelectionTopBar(
    selection: SongSelectionUiState,
    /** The songs in the list, which Ctrl+A picks */
    songs: List<PlaylistTab>,
    actions: SongSelectionActions,
    onOpenDialog: (SongSelectionDialog) -> Unit,
    removeLabel: String,
    modifier: Modifier = Modifier,
    windowInsets: WindowInsets = TopAppBarDefaults.windowInsets,
) {
    TopAppBar(
        modifier = modifier,
        windowInsets = windowInsets,
        colors = TopAppBarDefaults.topAppBarColors(containerColor = MaterialTheme.colorScheme.secondaryContainer),
        navigationIcon = {
            IconButton(onClick = actions::clearSongSelection) {
                Icon(Icons.Default.Close, stringResource(R.string.song_selection_action_clear))
            }
        },
        title = {
            val count = selection.selectedEntryIds.size
            Text(pluralStringResource(R.plurals.song_selection_count, count, count), maxLines = 1, overflow = TextOverflow.Ellipsis)
        },
        actions = {
            if (selection.canAddToFavorites) {
                IconButton(onClick = actions::addSelectedSongsToFavorites) {
                    Icon(Icons.Default.FavoriteBorder, stringResource(R.string.action_add_to_favorites))
                }
            }
            IconButton(onClick = { onOpenDialog(SongSelectionDialog.Playlists) }) {
                Icon(ImageVector.vectorResource(R.drawable.ic_playlist_add), stringResource(R.string.title_add_to_playlist_dialog))
            }
            IconButton(onClick = { onOpenDialog(SongSelectionDialog.Tags) }) {
                Icon(Icons.AutoMirrored.Filled.Label, stringResource(R.string.title_tags))
            }
            if (selection.canRemove) {
                IconButton(onClick = { onOpenDialog(SongSelectionDialog.Remove) }) {
                    Icon(Icons.Default.Delete, removeLabel)
                }
            }
        },
    )

    BackHandler(onBack = actions::clearSongSelection)

    ProvideKeyboardShortcutHelp(remember(selection.canRemove) { songSelectionShortcutHelp(selection.canRemove) })
    OnKeyboardShortcut { event ->
        val act = when {
            event.key == Key.A && event.modifiers.ctrlOnly && !event.modifiers.shift -> ({ actions.selectSongs(songs.map { it.entry.entryId }) })
            event.key == Key.Delete && event.modifiers == KeyModifiers.None && selection.canRemove -> ({ onOpenDialog(SongSelectionDialog.Remove) })
            else -> null
        }
        handleShortcut(event, act) {
            it()
            true
        }
    }
}

/** The shortcuts of a list with songs picked, for the list of keyboard shortcuts; without Delete unless they [canRemove] */
private fun songSelectionShortcutHelp(canRemove: Boolean) = ShortcutHelpGroup(
    title = R.string.shortcut_group_selection,
    shortcuts = listOfNotNull(
        ShortcutHelp(R.string.shortcut_select_all, KEYCODE_A, META_CTRL_ON),
        ShortcutHelp(R.string.shortcut_remove_selected, KEYCODE_FORWARD_DEL, 0).takeIf { canRemove },
        ShortcutHelp(R.string.song_selection_action_clear, KEYCODE_ESCAPE, 0),
    )
)

/** The dialogs about the picked songs, of which one is open at a time */
enum class SongSelectionDialog {
    /** Which playlists have the picked songs */
    Playlists,
    /** Which tags the picked songs have */
    Tags,
    /** Asks before removing the picked songs from their list */
    Remove,
}

/**
 * The [open] dialog about the picked songs, or nothing if it's null; [removeTitle] is what it asks before removing them. Place it
 * where it stays when the layout changes, so rotating keeps the dialog and what was typed in it.
 */
@Composable
fun SongSelectionDialogs(open: SongSelectionDialog?, selection: SongSelectionUiState, actions: SongSelectionActions, removeTitle: String, onDismiss: () -> Unit) {
    when (open) {
        SongSelectionDialog.Playlists -> SongSelectionPlaylistsDialog(selection, actions, onDismiss)
        SongSelectionDialog.Tags -> SongSelectionTagsDialog(selection, actions, onDismiss)
        SongSelectionDialog.Remove -> SongSelectionRemoveDialog(removeTitle, selection, actions, onDismiss)
        null -> Unit
    }
}

/** The checklist of which playlists have the picked songs */
@Composable
private fun SongSelectionPlaylistsDialog(selection: SongSelectionUiState, actions: SongSelectionActions, onDismiss: () -> Unit) {
    PlaylistChecklistDialog(
        checklist = selection.checklist,
        onChange = actions::changeSelectedSongsPlaylists,
        onCreatePlaylist = actions::createPlaylistForSelectedSongs,
        onDismiss = onDismiss,
    )
}

/** The checklist of which tags the picked songs have */
@Composable
private fun SongSelectionTagsDialog(selection: SongSelectionUiState, actions: SongSelectionActions, onDismiss: () -> Unit) {
    TagsDialog(checklist = selection.tagChecklist, onChange = actions::changeSelectedSongsTags, onDismiss = onDismiss)
}

/** The dialog that asks before removing the picked songs from their list */
@Composable
private fun SongSelectionRemoveDialog(title: String, selection: SongSelectionUiState, actions: SongSelectionActions, onDismiss: () -> Unit) {
    // the songs can be unpicked while it's open, if another device removes them
    LaunchedEffect(selection.canRemove) {
        if (!selection.canRemove) onDismiss()
    }
    if (!selection.canRemove) return

    val count = selection.selectedEntryIds.size
    ConfirmDeleteDialog(
        title = title,
        text = pluralStringResource(R.plurals.song_selection_remove_confirm_message, count, count),
        onConfirm = {
            onDismiss()
            actions.removeSelectedSongs()
        },
        onDismiss = onDismiss,
    )
}

/** Preview of [SongSelectionTopBar] with three songs picked */
@Composable @Preview
private fun SongSelectionTopBarPreview() {
    AppTheme {
        SongSelectionTopBar(
            selection = SongSelectionUiState(selectedEntryIds = setOf(1, 2, 3), canAddToFavorites = true, canRemove = true),
            songs = emptyList(),
            actions = object : SongSelectionActions {},
            onOpenDialog = {},
            removeLabel = stringResource(R.string.playlist_song_remove),
        )
    }
}
