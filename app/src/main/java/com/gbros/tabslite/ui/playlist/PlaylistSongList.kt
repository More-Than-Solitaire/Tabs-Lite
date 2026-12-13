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
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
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
import com.gbros.tabslite.ui.common.CenteredListWidth
import com.gbros.tabslite.ui.common.InfoCard
import com.gbros.tabslite.ui.common.SongListItemRow
import com.gbros.tabslite.ui.common.SongSelection
import com.gbros.tabslite.ui.common.songCardColors
import sh.calvin.reorderable.ReorderableItem
import sh.calvin.reorderable.rememberReorderableLazyListState

/**
 * The songs of a playlist, which can be dragged into another order and swiped away
 */
@Composable
fun PlaylistSongList(
    songs: List<PlaylistTab>,
    onNavigateToPlaylistEntry: (entryId: Int) -> Unit,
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
    // the songs in the order shown, which a drag changes before the move is saved
    var shownSongs by remember { mutableStateOf(songs) }

    DisposableEffect(songs) {
        // after a drag the saved order comes back the same as the one shown: keeping the list that's
        // shown then lets the reorder animation finish
        if (songs.map { it.entry.entryId } != shownSongs.map { it.entry.entryId }) {
            shownSongs = songs
        }
        onDispose { }
    }

    // the entry being dragged, so where it's dropped can be saved once the drag ends
    var draggedEntryId: Int? by remember { mutableStateOf(null) }
    val lazyListState = rememberLazyListState()
    val reorderableLazyListState = rememberReorderableLazyListState(lazyListState) { from, to ->
        shownSongs = shownSongs.toMutableList().apply {
            add(to.index, removeAt(from.index))
        }
        draggedEntryId = from.key as? Int
    }

    if (isLoading) {
        // shows nothing until the playlist is read, which is quick, so a spinner would only flash
    } else if (songs.isEmpty()) {
        Box(
            contentAlignment = Alignment.Center,
            modifier = Modifier
                .fillMaxSize()
                .padding(all = 16.dp)
        ) {
            InfoCard(text = stringResource(id = R.string.playlist_empty_description))
        }
    } else {
        CenteredListWidth(contentPadding = PaddingValues(8.dp)) { padding ->
            LazyColumn(
                modifier = Modifier.fillMaxSize(),
                state = lazyListState,
                contentPadding = padding,
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                // key by entry ID, not the entry itself: lazy list keys are kept in saved instance state, and
                // the entry includes the full tab content, which overflows the binder limit for big playlists
                items(shownSongs, key = { it.entry.entryId }) { song ->
                    val entryId = song.entry.entryId
                    ReorderableItem(reorderableLazyListState, key = entryId) { isDragging ->
                        val interactionSource = remember { MutableInteractionSource() }
                        SwipeToRemove(
                            onRemove = { onRemove(song) },
                            enabled = !isDragging && selectedEntryIds.isEmpty(),
                        ) {
                            PlaylistSongRow(
                                song = song.tab,
                                selected = entryId in selectedEntryIds,
                                interactionSource = interactionSource,
                                onClick = { if (selectedEntryIds.isEmpty()) onNavigateToPlaylistEntry(entryId) else onToggleSelected(entryId) },
                                onLongClick = { onToggleSelected(entryId) },
                                dragHandleModifier = Modifier.draggableHandle(
                                    onDragStopped = {
                                        // save where the song was dropped, by its new neighbour's
                                        // entry ID: the shown list can be ahead of the state while
                                        // an earlier move is still being saved
                                        draggedEntryId?.let { dragged ->
                                            dropTarget(shownSongs, dragged)?.let { (targetEntryId, after) ->
                                                onReorder(dragged, targetEntryId, after)
                                            }
                                        }
                                        draggedEntryId = null
                                    },
                                    interactionSource = interactionSource
                                ),
                            )
                        }
                    }
                }
            }
        }
    }
}

/**
 * A song's card in a playlist, with the handle it's dragged by
 *
 * @param interactionSource Shared by the card and the handle, so pressing either shows on the card
 */
@Composable
private fun PlaylistSongRow(
    song: Tab,
    selected: Boolean,
    interactionSource: MutableInteractionSource,
    onClick: () -> Unit,
    onLongClick: () -> Unit,
    dragHandleModifier: Modifier,
) {
    Card(
        modifier = Modifier
            .clip(CardDefaults.shape)
            .combinedClickable(
                interactionSource = interactionSource,
                indication = ripple(),
                onClick = onClick,
                onLongClick = onLongClick,
            ),
        colors = songCardColors(selected),
    ) {
        Row {
            IconButton(modifier = dragHandleModifier, onClick = {}) {
                Icon(
                    imageVector = ImageVector.vectorResource(R.drawable.ic_drag_handle),
                    contentDescription = stringResource(R.string.generic_action_drag_to_reorder)
                )
            }
            SongListItemRow(song = song, selected = selected)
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

@Composable @Preview
private fun PlaylistSongListPreview() {
    AppTheme {
        PlaylistSongList(songs = playlistSongsForPreview(20), onNavigateToPlaylistEntry = {}, onReorder = { _, _, _ -> }, onRemove = {})
    }
}

@Composable @Preview
private fun EmptyPlaylistSongListPreview() {
    AppTheme {
        PlaylistSongList(
            songs = listOf(),
            onNavigateToPlaylistEntry = {},
            onReorder = { _, _, _ -> },
            onRemove = {}
        )
    }
}

internal fun playlistSongsForPreview(size: Int): List<PlaylistTab> = List(size) { id ->
    PlaylistTab(
        tab = Tab(tabId = (id * 20).toString(), songId = "12", songName = "Song $id", artistName = "Artist name", versionsCount = 4, type = "Chords", part = "part", version = 2, tonalityName = "D", versionDescription = "version desc"),
        entry = PlaylistEntry(entryId = id, playlistId = 1, tabId = (id * 20).toString(), nextEntryId = if (id < size - 1) id + 1 else null, prevEntryId = if (id > 0) id - 1 else null, dateAdded = 0, transpose = 0),
    )
}
