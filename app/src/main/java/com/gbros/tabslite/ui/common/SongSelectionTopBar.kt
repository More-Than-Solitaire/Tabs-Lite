package com.gbros.tabslite.ui.common

import androidx.compose.material.icons.automirrored.filled.Label
import com.gbros.tabslite.data.tag.TagRepository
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
import com.gbros.tabslite.data.playlist.Playlist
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
 * What a screen whose songs can be picked (see [SongSelection]) does with them, passed through the
 * screen as one value
 */
class SongSelectionActions(
    /** Pick or unpick the song in a playlist entry */
    val onToggleSong: (entryId: Int) -> Unit = {},
    /** Pick the songs in these playlist entries too */
    val onSelectSongs: (entryIds: List<Int>) -> Unit = {},
    /** Stop picking songs */
    val onClear: () -> Unit = {},
    /** Create a playlist from the picked songs' checklist */
    val onCreatePlaylist: (title: String, description: String) -> Unit = { _, _ -> },
    /** Add the picked songs to some playlists and remove them from others */
    val onChangePlaylists: (add: List<Playlist>, remove: List<Playlist>) -> Unit = { _, _ -> },
    /** Add tags to the picked songs and remove others from them */
    val onChangeTags: (TagRepository.Change) -> Unit = {},
    /** Add the picked songs to Favorites */
    val onAddToFavorites: () -> Unit = {},
    /** Remove the picked songs from the list they're in */
    val onRemove: () -> Unit = {},
)

/**
 * The bar over the top of a song list while songs are picked: how many, a button to stop picking (as Back does), and what
 * can be done with them. [onRemoveClick], whose button reads [removeLabel], should ask before removing them.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SongSelectionTopBar(
    selection: SongSelectionUiState,
    /** The songs in the list, which Ctrl+A picks */
    songs: List<PlaylistTab>,
    actions: SongSelectionActions,
    onPlaylistsClick: () -> Unit,
    onTagsClick: () -> Unit,
    onRemoveClick: () -> Unit,
    removeLabel: String,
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
            Text(pluralStringResource(R.plurals.song_selection_count, count, count), maxLines = 1, overflow = TextOverflow.Ellipsis)
        },
        actions = {
            if (selection.canAddToFavorites) {
                IconButton(onClick = actions.onAddToFavorites) {
                    Icon(Icons.Default.FavoriteBorder, stringResource(R.string.action_add_to_favorites))
                }
            }
            IconButton(onClick = onPlaylistsClick) {
                Icon(ImageVector.vectorResource(R.drawable.ic_playlist_add), stringResource(R.string.title_add_to_playlist_dialog))
            }
            IconButton(onClick = onTagsClick) {
                Icon(Icons.AutoMirrored.Filled.Label, stringResource(R.string.title_tags))
            }
            if (selection.canRemove) {
                IconButton(onClick = onRemoveClick) {
                    Icon(Icons.Default.Delete, removeLabel)
                }
            }
        },
    )

    BackHandler(onBack = actions.onClear)

    ProvideKeyboardShortcutHelp(remember(selection.canRemove) { songSelectionShortcutHelp(selection.canRemove) })
    OnKeyboardShortcut { event ->
        val act = when {
            event.key == Key.A && event.modifiers.ctrlOnly && !event.modifiers.shift -> ({ actions.onSelectSongs(songs.map { it.entry.entryId }) })
            event.key == Key.Delete && event.modifiers == KeyModifiers.None && selection.canRemove -> onRemoveClick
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

/**
 * The checklist of which playlists have the picked songs. Place it where it stays when the
 * layout changes, so rotating keeps it and what was typed in it.
 */
@Composable
fun SongSelectionPlaylistsDialog(selection: SongSelectionUiState, actions: SongSelectionActions, onDismiss: () -> Unit) {
    PlaylistChecklistDialog(
        checklist = selection.checklist,
        onChange = actions.onChangePlaylists,
        onCreatePlaylist = actions.onCreatePlaylist,
        onDismiss = onDismiss,
    )
}

/** The checklist of which tags the picked songs have; place it as [SongSelectionPlaylistsDialog] */
@Composable
fun SongSelectionTagsDialog(selection: SongSelectionUiState, actions: SongSelectionActions, onDismiss: () -> Unit) {
    TagsDialog(checklist = selection.tagChecklist, onChange = actions.onChangeTags, onDismiss = onDismiss)
}

/** The dialog that asks before removing the picked songs from their list; place it as [SongSelectionPlaylistsDialog] */
@Composable
fun SongSelectionRemoveDialog(title: String, selection: SongSelectionUiState, actions: SongSelectionActions, onDismiss: () -> Unit) {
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
            actions.onRemove()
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
            actions = SongSelectionActions(),
            onPlaylistsClick = {},
            onTagsClick = {},
            onRemoveClick = {},
            removeLabel = stringResource(R.string.playlist_song_remove),
        )
    }
}
