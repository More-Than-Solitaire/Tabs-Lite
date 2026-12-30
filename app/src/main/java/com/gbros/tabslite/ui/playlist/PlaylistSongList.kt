package com.gbros.tabslite.ui.playlist

import androidx.compose.foundation.layout.Spacer
import androidx.compose.ui.unit.Dp
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.material.icons.filled.MoreVert
import com.gbros.tabslite.ui.common.playsLabel
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.material3.Text
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.DropdownMenu
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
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
import androidx.compose.runtime.LaunchedEffect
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
import com.gbros.tabslite.data.tag.SongTag
import com.gbros.tabslite.ui.common.ConfirmDeleteDialog
import com.gbros.tabslite.data.playlist.PlaylistEntry
import com.gbros.tabslite.data.playlist.PlaylistTab
import com.gbros.tabslite.data.tab.Tab
import com.gbros.tabslite.ui.theme.AppTheme
import com.gbros.tabslite.ui.common.CenteredListWidth
import com.gbros.tabslite.ui.common.navigationBarPadding
import com.gbros.tabslite.ui.common.InfoCard
import com.gbros.tabslite.ui.common.SongListItemRow
import com.gbros.tabslite.ui.common.SongSelection
import com.gbros.tabslite.ui.common.songCardColors
import sh.calvin.reorderable.ReorderableItem
import sh.calvin.reorderable.rememberReorderableLazyListState

/** The songs of a playlist, which can be swiped away and, if they [canReorder], dragged into another order */
@Composable
fun PlaylistSongList(
    songs: List<PlaylistTab>,
    onNavigateToPlaylistEntry: (entryId: Int) -> Unit,
    /** Move the song in the entry with `entryId` to just after (if `after`) or before the one in `targetEntryId` */
    onReorder: (entryId: Int, targetEntryId: Int, after: Boolean) -> Unit,
    onRemove: (tabToRemove: PlaylistTab) -> Unit,
    /** The playlist entries of the songs picked to add to another playlist (see [SongSelection]) */
    selectedEntryIds: Set<Int> = emptySet(),
    /**
     * Pick or unpick a song. A long press picks a song; while any are picked, a tap picks or
     * unpicks instead of opening the song, and songs can't be swiped away.
     */
    onToggleSelected: (entryId: Int) -> Unit = {},
    /** The tabs moderators answered about that the user hasn't seen the answer to, marked with an icon */
    newResponseTabIds: Set<String> = emptySet(),
    /** The user's tags on each song, by its tab's ID */
    tagsOfTabs: Map<String, List<SongTag>> = emptyMap(),
    /** Whether the playlist hasn't been read yet, so nothing is shown rather than the empty playlist card */
    isLoading: Boolean = false,
    /** Whether songs can be moved: not while they're in another order than the playlist's or some are left out, as where they'd go isn't clear */
    canReorder: Boolean = true,
    /** Shown while there are no songs */
    emptyListText: String = stringResource(R.string.playlist_empty_description),
    /** When each song was last played ([com.gbros.tabslite.ui.common.SongListUiState.lastPlayed]), which the songs then say; null to say nothing */
    lastPlayed: Map<String, Long>? = null,
    /** How many times each song was played ([com.gbros.tabslite.ui.common.SongListUiState.timesPlayed]), which the songs then say; null to say nothing */
    timesPlayed: Map<String, Int>? = null,
    /** The space below the last song, inside the scrolling list */
    bottomPadding: Dp = navigationBarPadding(extra = 8.dp).calculateBottomPadding(),
    /** Scrolls with the songs, above them, and stays while there are none; null for nothing */
    header: (@Composable () -> Unit)? = null,
) {
    // Only the order is kept here, for drag-to-reorder: each row reads its tab from [songs], so a
    // change to a tab (its content arriving, a new status or name) shows right away.
    val incomingOrder = songs.map { it.entry.entryId }
    var entryOrder by remember { mutableStateOf(incomingOrder) }
    // the incoming order [entryOrder] was last taken from
    var followedOrder by remember { mutableStateOf(incomingOrder) }
    // the entry that was dragged to another place, until where it was dropped is saved
    var movedEntryId: Int? by remember { mutableStateOf(null) }

    val lazyListState = rememberLazyListState()
    val reorderableLazyListState = rememberReorderableLazyListState(lazyListState) { from, to ->
        // by key: the list can have changed since the rows these indexes are of were laid out
        val entryId = from.key as? Int
        val targetEntryId = to.key as? Int
        if (entryId != null && targetEntryId != null) {
            entryOrder = entryOrder.moved(entryId, targetEntryId, after = to.index > from.index)
            movedEntryId = entryId
        }
    }
    val anyDragging = reorderableLazyListState.isAnyItemDragging

    // Follow every change to the incoming order (a saved move, a song added or removed, a sync from
    // another device), but not while a song is dragged, which would move the rows under the finger.
    if (!anyDragging && movedEntryId == null && incomingOrder != followedOrder) {
        followedOrder = incomingOrder
        entryOrder = incomingOrder
    }
    val songsById = songs.associateBy { it.entry.entryId }
    // the song being removed from its menu, until it's confirmed
    var removingEntryId: Int? by rememberSaveable { mutableStateOf(null) }
    val shownSongs = entryOrder.mapNotNull { songsById[it] }

    // Once the drag ends, save where the song was dropped, by its new neighbour's entry ID: the shown
    // list can be ahead of the state while an earlier move is still being saved.
    LaunchedEffect(anyDragging, movedEntryId) {
        val entryId = movedEntryId
        if (!anyDragging && entryId != null) {
            // without songs removed during the drag
            val drop = dropTarget(entryOrder.filter { it in songsById }, entryId)
            // the move on top of any change that came during the drag, which is what will be saved
            followedOrder = incomingOrder
            entryOrder = if (drop == null) incomingOrder else incomingOrder.moved(entryId, drop.first, after = drop.second)
            movedEntryId = null
            if (drop != null && canReorder) onReorder(entryId, drop.first, drop.second)
        }
    }

    if (isLoading) {
        // shows nothing until the playlist is read, which is quick, so a spinner would only flash
    } else if (songs.isEmpty() && header == null) {
        Box(
            contentAlignment = Alignment.Center,
            modifier = Modifier
                .fillMaxSize()
                .padding(all = 16.dp)
        ) {
            InfoCard(text = emptyListText)
        }
    } else {
        CenteredListWidth(contentPadding = PaddingValues(start = 8.dp, end = 8.dp, bottom = bottomPadding)) { padding ->
            LazyColumn(
                modifier = Modifier.fillMaxSize(),
                state = lazyListState,
                contentPadding = padding,
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                // always there, or a list at the top would follow its first song down when it's sorted, or scroll past a new header
                item(key = "top") { Spacer(modifier = Modifier) }
                if (header != null) item(key = "header") { header() }
                if (songs.isEmpty()) item(key = "empty") { InfoCard(text = emptyListText) }
                // key by entry ID, not the song itself: lazy list keys are kept in saved instance state, and
                // the song includes the full tab content, which overflows the binder limit for big playlists
                itemsIndexed(shownSongs, key = { _, song -> song.entry.entryId }) { index, song ->
                    val entryId = song.entry.entryId
                    ReorderableItem(reorderableLazyListState, key = entryId) { isDragging ->
                        val interactionSource = remember { MutableInteractionSource() }
                        SwipeToRemove(
                            onRemove = { onRemove(song) },
                            enabled = !isDragging && selectedEntryIds.isEmpty(),
                        ) {
                            PlaylistSongRow(
                                song = song.tab,
                                selecting = selectedEntryIds.isNotEmpty(),
                                selected = entryId in selectedEntryIds,
                                hasNewResponse = song.tab.tabId in newResponseTabIds,
                                tags = tagsOfTabs[song.tab.tabId].orEmpty(),
                                interactionSource = interactionSource,
                                onClick = { if (selectedEntryIds.isEmpty()) onNavigateToPlaylistEntry(entryId) else onToggleSelected(entryId) },
                                onLongClick = { onToggleSelected(entryId) },
                                detail = playsLabel(song, lastPlayed, timesPlayed),
                            ) {
                                if (canReorder) SongHandle(
                                    modifier = Modifier.draggableHandle(interactionSource = interactionSource),
                                    previousEntryId = shownSongs.getOrNull(index - 1)?.entry?.entryId,
                                    nextEntryId = shownSongs.getOrNull(index + 1)?.entry?.entryId,
                                    onMove = { targetEntryId, after -> onReorder(entryId, targetEntryId, after) },
                                    onRemove = { removingEntryId = entryId },
                                ) else SongMenu(onRemove = { removingEntryId = entryId })
                            }
                        }
                    }
                }
            }
        }
    }

    val removing = removingEntryId?.let(songsById::get)
    if (removing != null) {
        ConfirmDeleteDialog(
            title = stringResource(R.string.playlist_entry_remove_confirm_title),
            text = stringResource(R.string.playlist_entry_remove_confirm_message),
            onConfirm = { removingEntryId = null; onRemove(removing) },
            onDismiss = { removingEntryId = null },
        )
    }
}

/**
 * The handle a song is dragged by. Tapping it opens a menu to move the song next to [previousEntryId] or
 * [nextEntryId] (null at either end) or remove it, for those who can't drag or swipe.
 */
@Composable
private fun SongHandle(
    previousEntryId: Int?,
    nextEntryId: Int?,
    onMove: (targetEntryId: Int, after: Boolean) -> Unit,
    onRemove: () -> Unit,
    modifier: Modifier = Modifier,
) {
    var showMenu by remember { mutableStateOf(false) }
    Box {
        IconButton(modifier = modifier, onClick = { showMenu = true }) {
            Icon(
                imageVector = ImageVector.vectorResource(R.drawable.ic_drag_handle),
                contentDescription = stringResource(R.string.generic_action_drag_to_reorder)
            )
        }
        DropdownMenu(expanded = showMenu, onDismissRequest = { showMenu = false }) {
            if (previousEntryId != null) {
                DropdownMenuItem(
                    text = { Text(stringResource(R.string.playlist_song_move_up)) },
                    onClick = { showMenu = false; onMove(previousEntryId, false) },
                )
            }
            if (nextEntryId != null) {
                DropdownMenuItem(
                    text = { Text(stringResource(R.string.playlist_song_move_down)) },
                    onClick = { showMenu = false; onMove(nextEntryId, true) },
                )
            }
            DropdownMenuItem(
                text = { Text(stringResource(R.string.playlist_song_remove)) },
                onClick = { showMenu = false; onRemove() },
            )
        }
    }
}

/** The button in place of a song's handle while it can't be moved, whose menu removes the song, for those who can't swipe */
@Composable
private fun SongMenu(onRemove: () -> Unit) {
    var showMenu by remember { mutableStateOf(false) }
    Box {
        IconButton(onClick = { showMenu = true }) {
            Icon(Icons.Default.MoreVert, contentDescription = stringResource(R.string.playlist_menu_more))
        }
        DropdownMenu(expanded = showMenu, onDismissRequest = { showMenu = false }) {
            DropdownMenuItem(text = { Text(stringResource(R.string.playlist_song_remove)) }, onClick = { showMenu = false; onRemove() })
        }
    }
}

/**
 * A song's card in a playlist, with its [handle], which a check mark replaces while [selecting]. [interactionSource]
 * is shared by the card and the handle, so pressing either shows on the card.
 */
@Composable
private fun PlaylistSongRow(
    song: Tab,
    selecting: Boolean,
    selected: Boolean,
    hasNewResponse: Boolean,
    tags: List<SongTag>,
    interactionSource: MutableInteractionSource,
    onClick: () -> Unit,
    onLongClick: () -> Unit,
    detail: String?,
    handle: @Composable () -> Unit,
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
        Row(verticalAlignment = Alignment.CenterVertically) {
            if (selecting) {
                Box(modifier = Modifier.size(48.dp), contentAlignment = Alignment.Center) {
                    Icon(
                        imageVector = if (selected) Icons.Default.CheckCircle else Icons.Default.RadioButtonUnchecked,
                        contentDescription = stringResource(if (selected) R.string.song_selected else R.string.song_not_selected),
                        tint = if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            } else {
                handle()
            }
            // the check mark beside it shows whether it's picked
            SongListItemRow(song = song, showSelectedIcon = false, hasNewResponse = hasNewResponse, tags = tags, detail = detail)
        }
    }
}

/** These entry IDs with [entryId] moved to just after [targetEntryId] if [after], else just before it; unchanged if either isn't there */
private fun List<Int>.moved(entryId: Int, targetEntryId: Int, after: Boolean): List<Int> {
    if (entryId == targetEntryId || entryId !in this || targetEntryId !in this) return this
    val others = this - entryId
    val index = others.indexOf(targetEntryId) + if (after) 1 else 0
    return others.take(index) + entryId + others.drop(index)
}

/**
 * Where the song in the entry with [entryId] was dropped in [entryIds]: the entry it's now just after, or the one
 * it's just before if it's first (`after` is false). Null if it isn't there or is the only song.
 */
private fun dropTarget(entryIds: List<Int>, entryId: Int): Pair<Int, Boolean>? {
    val index = entryIds.indexOf(entryId)
    return when {
        index < 0 -> null
        index > 0 -> entryIds[index - 1] to true
        else -> entryIds.getOrNull(1)?.let { it to false }
    }
}

/** Preview of [PlaylistSongList] with 20 songs */
@Composable @Preview
private fun PlaylistSongListPreview() {
    AppTheme {
        PlaylistSongList(songs = playlistSongsForPreview(20), onNavigateToPlaylistEntry = {}, onReorder = { _, _, _ -> }, onRemove = {})
    }
}

/** Preview of [PlaylistSongList] for an empty playlist */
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

/** [size] songs of a made-up playlist, linked in order, for previews */
internal fun playlistSongsForPreview(size: Int): List<PlaylistTab> = List(size) { id ->
    PlaylistTab(
        tab = Tab(tabId = (id * 20).toString(), songId = "12", songName = "Song $id", artistName = "Artist name", versionsCount = 4, type = "Chords", part = "part", version = 2, tonalityName = "D", versionDescription = "version desc"),
        entry = PlaylistEntry(entryId = id, playlistId = 1, tabId = (id * 20).toString(), nextEntryId = if (id < size - 1) id + 1 else null, prevEntryId = if (id > 0) id - 1 else null, dateAdded = 0, transpose = 0),
    )
}
