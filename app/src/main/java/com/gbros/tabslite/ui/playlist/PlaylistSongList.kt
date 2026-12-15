package com.gbros.tabslite.ui.playlist

import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.RadioButtonUnchecked
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ripple
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.res.vectorResource
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import com.gbros.tabslite.R
import com.gbros.tabslite.data.playlist.PlaylistEntry
import com.gbros.tabslite.data.playlist.PlaylistTab
import com.gbros.tabslite.data.tab.Tab
import com.gbros.tabslite.ui.theme.AppTheme
import com.gbros.tabslite.utilities.AppLog
import com.gbros.tabslite.utilities.TAG
import com.gbros.tabslite.ui.common.CenteredListWidth
import com.gbros.tabslite.ui.common.InfoCard
import com.gbros.tabslite.ui.common.SongListItem
import sh.calvin.reorderable.ReorderableItem
import sh.calvin.reorderable.rememberReorderableLazyListState

/**
 * Represents a playlist of songs.  Handles reordering of songs.
 */
@Composable
fun PlaylistSongList(
    songs: List<PlaylistTab>,
    navigateToTabByPlaylistEntryId: (entryId: Int) -> Unit,
    /**
     * Move the song in the entry with `entryId` to just after (if `after`) or before the one in
     * `targetEntryId`, once a drag ends
     */
    onReorder: (entryId: Int, targetEntryId: Int, after: Boolean) -> Unit,
    onRemove: (tabToRemove: PlaylistTab) -> Unit,
    /**
     * The playlist entries of the songs picked to add to another playlist (see [SongSelection])
     */
    selectedEntryIds: Set<Int> = emptySet(),
    /**
     * Pick or unpick a song. A long press picks a song; while any are picked, a tap picks or
     * unpicks instead of opening the song, and songs can't be swiped away.
     */
    onToggleSelected: (entryId: Int) -> Unit = {},
    /**
     * Whether the playlist hasn't been read yet, so nothing is shown rather than the empty playlist card
     */
    isLoading: Boolean = false,
) {
    // Use remember to create a MutableState object with a mutable collection type
    var reorderedSongsForDisplay by remember { mutableStateOf(songs) }

    // Observe changes in songs and update current songs accordingly
    DisposableEffect(songs) {
        // normally this effect will run when the list is reordered, in which case reorderedSongsForDisplay
        // should already match the incoming list. Avoiding reassigning reorderedSongsForDisplay prevents
        // the need for a redraw with a new list, allowing reorder animations to complete.
        if (!equals(songs, reorderedSongsForDisplay)) {
            AppLog.d(TAG, "Reassigning reorderedSongsForDisplay due to list inequality")
            reorderedSongsForDisplay = songs.toMutableList()
        }
        onDispose { }  // only run this effect once per update to songs
    }

    // the entry being dragged, so where it's dropped can be saved once the drag ends
    var draggedEntryId: Int? by remember { mutableStateOf(null) }
    val lazyListState = rememberLazyListState()
    val reorderableLazyListState = rememberReorderableLazyListState(lazyListState) { from, to ->
        reorderedSongsForDisplay = reorderedSongsForDisplay.toMutableList().apply {
            add(to.index, removeAt(from.index))
        }
        draggedEntryId = from.key as? Int
    }

    if (isLoading) {
        // shows nothing until the playlist is read, which is quick, so a spinner would only flash
    } else if (songs.isEmpty()) {
        // empty playlist
        Box(
            contentAlignment = Alignment.Center,
            modifier = Modifier
                .fillMaxSize()
                .padding(all = 16.dp)
        ) {
            InfoCard(text = stringResource(id = R.string.playlist_empty_description))
        }
    }
    else {
        CenteredListWidth(contentPadding = PaddingValues(8.dp)) { padding ->
            LazyColumn(
                modifier = Modifier.fillMaxSize(),
                state = lazyListState,
                contentPadding = padding,
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                // key by entry ID, not the entry itself: lazy list keys are kept in saved instance state, and
                // the entry includes the full tab content, which overflows the binder limit for big playlists
                items(reorderedSongsForDisplay, key = { it.entry.entryId }) {
                    ReorderableItem(reorderableLazyListState, key = it.entry.entryId) { isDragging ->
                        val interactionSource = remember { MutableInteractionSource() }
                        MaterialSwipeToDismiss(
                            onRemove = { onRemove(it) },
                            enable = !isDragging && selectedEntryIds.isEmpty(),
                            content = {
                                val selected = it.entry.entryId in selectedEntryIds
                                Card(
                                    modifier = Modifier
                                        .clip(CardDefaults.shape)
                                        .combinedClickable(
                                            interactionSource = interactionSource,
                                            indication = ripple(),
                                            onClick = {
                                                if (selectedEntryIds.isEmpty()) navigateToTabByPlaylistEntryId(it.entry.entryId)
                                                else onToggleSelected(it.entry.entryId)
                                            },
                                            onLongClick = { onToggleSelected(it.entry.entryId) },
                                        ),
                                    colors = if (selected) CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.primaryContainer) else CardDefaults.cardColors(),
                                ) {
                                    Row(verticalAlignment = Alignment.CenterVertically) {
                                        if (selectedEntryIds.isNotEmpty()) {
                                            // while songs are picked, a check mark replaces the drag handle,
                                            // and songs can't be reordered
                                            Box(modifier = Modifier.size(48.dp), contentAlignment = Alignment.Center) {
                                                Icon(
                                                    imageVector = if (selected) Icons.Default.CheckCircle else Icons.Default.RadioButtonUnchecked,
                                                    contentDescription = stringResource(if (selected) R.string.song_selected else R.string.song_not_selected),
                                                    tint = if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                                                )
                                            }
                                        } else IconButton(
                                            modifier = Modifier.draggableHandle(
                                                onDragStopped = {
                                                    // save where the song was dropped, by its new neighbour's
                                                    // entry ID: the shown list can be ahead of the state while
                                                    // an earlier move is still being saved
                                                    draggedEntryId?.let { entryId ->
                                                        dropTarget(reorderedSongsForDisplay, entryId)?.let { (targetEntryId, after) ->
                                                            onReorder(entryId, targetEntryId, after)
                                                        }
                                                    }
                                                    draggedEntryId = null
                                                },
                                                interactionSource = interactionSource
                                            ),
                                            onClick = {},
                                        ) {
                                            Icon(
                                                imageVector = ImageVector.vectorResource(R.drawable.ic_drag_handle),
                                                contentDescription = stringResource(R.string.generic_action_drag_to_reorder)
                                            )
                                        }
                                        // the check mark beside it shows whether it's picked
                                        SongListItem(song = it.tab, selected = selected, showSelectedIcon = false)
                                    }
                                }
                            }
                        )
                    }
                }
            }
        }
    }
}

/**
 * Where the song in the entry with [entryId] was dropped in [songs]: the entry it's now just after,
 * or the one it's just before if it's first (`after` is false). Null if it isn't there or is the
 * only song.
 */
private fun dropTarget(songs: List<PlaylistTab>, entryId: Int): Pair<Int, Boolean>? {
    val index = songs.indexOfFirst { it.entry.entryId == entryId }
    return when {
        index < 0 -> null
        index > 0 -> songs[index - 1].entry.entryId to true
        else -> songs.getOrNull(1)?.let { it.entry.entryId to false }
    }
}

/**
 * Check equality of two playlists. Checks that the entries are the same entries, not just the contents
 */
private fun equals (playlist1: List<PlaylistTab>, playlist2: List<PlaylistTab>): Boolean {
    if (playlist1.size != playlist2.size) {
        return false
    }

    for (i in playlist1.indices) {
        if (playlist1[i].entry.entryId != playlist2[i].entry.entryId) {
            return false
        }
    }

    return true
}

@Composable @Preview
private fun PlaylistSongListPreview() {
    AppTheme {
        PlaylistSongList(songs = createListOfTabWithPlaylistEntry(20), navigateToTabByPlaylistEntryId = {}, onReorder = { _, _, _ -> }, onRemove = {})
    }
}

@Composable @Preview
private fun EmptyPlaylistSongListPreview() {
    AppTheme {
        PlaylistSongList(
            songs = listOf(),
            navigateToTabByPlaylistEntryId = {},
            onReorder = { _, _, _ -> },
            onRemove = {}
        )
    }
}

private fun createListOfTabWithPlaylistEntry(size: Int): List<PlaylistTab> {
    val listOfEntries = mutableListOf<PlaylistTab>()
    for (id in 0..size) {
        listOfEntries.add(PlaylistTab(
            tab = Tab(tabId = (id * 20).toString(), songId = "12", songName = "Song $id", artistName = "Artist name", versionsCount = 4, type = "Chords", part = "part", version = 2, tonalityName = "D", versionDescription = "version desc"),
            entry = PlaylistEntry(entryId = id, playlistId = 1, tabId = (id * 20).toString(), nextEntryId = if (id < size) id + 1 else null, prevEntryId = if (id > 0) id - 1 else null, dateAdded = 0, transpose = 0),
        ))
    }

    return listOfEntries
}
