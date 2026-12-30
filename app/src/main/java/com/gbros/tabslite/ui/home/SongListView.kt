package com.gbros.tabslite.ui.home

import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeContent
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import com.gbros.tabslite.R
import com.gbros.tabslite.data.tag.SongTag
import com.gbros.tabslite.data.playlist.PlaylistEntry
import com.gbros.tabslite.data.playlist.PlaylistTab
import com.gbros.tabslite.data.tab.Tab
import com.gbros.tabslite.ui.common.CenteredListWidth
import com.gbros.tabslite.ui.common.InfoCard
import com.gbros.tabslite.ui.common.SongListItem
import com.gbros.tabslite.ui.common.SongSelection
import com.gbros.tabslite.ui.common.longAgo
import com.gbros.tabslite.ui.theme.AppTheme
import kotlinx.coroutines.flow.first

/** How many songs from the end of a list more are fetched, so they're usually there before the user is */
private const val LOAD_MORE_BEFORE_END = 10

/** A page of songs on the home screen (Favorites or Popular) */
@Composable
fun SongListView(
    modifier: Modifier = Modifier,
    songs: List<PlaylistTab>,
    onNavigateToTab: (tabId: String) -> Unit,
    verticalArrangement: Arrangement.Vertical = Arrangement.spacedBy(4.dp),
    emptyListText: String = stringResource(id = R.string.message_empty_list),
    /** The playlist entries of the songs picked to add to a playlist (see [SongSelection]) */
    selectedEntryIds: Set<Int> = emptySet(),
    /**
     * Pick or unpick a song, or null if songs can't be picked from this list. A long press picks a
     * song; while any are picked, a tap picks or unpicks instead of opening the song.
     */
    onToggleSelected: ((entryId: Int) -> Unit)? = null,
    /** The tabs moderators answered about that the user hasn't seen the answer to, marked with an icon */
    newResponseTabIds: Set<String> = emptySet(),
    /** The user's tags on each song, by its tab's ID */
    tagsOfTabs: Map<String, List<SongTag>> = emptyMap(),
    /** When each song was last played, by its tab's ID, in ms since the epoch, which the songs then say; null to say nothing */
    lastPlayed: Map<String, Long>? = null,
    /** How many times each song was played, by its tab's ID, which the songs then say; null to say nothing */
    timesPlayed: Map<String, Int>? = null,
    /** Scrolls with the songs, above them, and stays while there are none; null for nothing */
    header: (@Composable () -> Unit)? = null,
    /** Scrolls with the songs, below them. While there are none it's below the [header], or without one shows instead of [emptyListText]; null for nothing */
    footer: (@Composable () -> Unit)? = null,
    /** Whether the songs haven't been read yet, so nothing is shown rather than [emptyListText] */
    isLoading: Boolean = false,
    /** Called when the last songs are nearly on screen, again after [songs] changes; null while there's nothing to do then */
    onNearEnd: (() -> Unit)? = null,
){
    val listState = rememberLazyListState()
    if (onNearEnd != null) NearEndEffect(listState, songs, onNearEnd)
    Column {
        if (isLoading) {
            // shows nothing until the songs are read, which is quick, so a spinner would only flash
        } else if (songs.isEmpty() && header == null) {
            Box(
                contentAlignment = Alignment.Center,
                modifier = Modifier
                    .fillMaxSize()
                    .padding(all = 16.dp)
            ) {
                if (footer != null) footer() else InfoCard(text = emptyListText)
            }
        } else {
            CenteredListWidth { padding ->
                LazyColumn(
                    state = listState,
                    verticalArrangement = verticalArrangement,
                    contentPadding = padding,
                    modifier = modifier
                ) {
                    item {
                        Spacer(modifier = Modifier.height(height = 6.dp))
                        Spacer(modifier = Modifier.windowInsetsPadding(WindowInsets(
                            top = WindowInsets.safeDrawing.getTop(LocalDensity.current),
                        )))
                    }
                    if (header != null) item(key = "header") { header() }
                    if (songs.isEmpty()) item(key = "empty") { InfoCard(text = emptyListText) }
                    items(songs, key = { it.entry.entryId }) { song ->
                        val open = { onNavigateToTab(song.tab.tabId) }
                        SongListItem(
                            modifier = if (onToggleSelected == null) {
                                Modifier.clickable(onClick = open)
                            } else {
                                Modifier.combinedClickable(
                                    onClick = { if (selectedEntryIds.isEmpty()) open() else onToggleSelected(song.entry.entryId) },
                                    onLongClick = { onToggleSelected(song.entry.entryId) },
                                )
                            },
                            song = song.tab,
                            selected = song.entry.entryId in selectedEntryIds,
                            hasNewResponse = song.tab.tabId in newResponseTabIds,
                            tags = tagsOfTabs[song.tab.tabId].orEmpty(),
                            detail = lastPlayed?.let { lastPlayedLabel(it[song.tab.tabId], song.entry.dateAdded) } ?: timesPlayed?.let { timesPlayedLabel(it[song.tab.tabId] ?: 0) },
                        )
                    }
                    if (footer != null) item(key = "footer") { footer() }
                    item {
                        Spacer(modifier = Modifier.height(height = 24.dp))
                        Spacer(modifier = Modifier.windowInsetsPadding(WindowInsets.safeContent.only(WindowInsetsSides.Bottom)))
                    }
                }
            }
        }
    }
}

/** Calls [onNearEnd] once one of the last of [songs] is on screen in [listState] */
@Composable
private fun NearEndEffect(listState: LazyListState, songs: List<PlaylistTab>, onNearEnd: () -> Unit) {
    val currentOnNearEnd by rememberUpdatedState(onNearEnd)
    // by key, since just after songs are added the layout is still the old one, whose end isn't the list's any more
    val lastEntryIds = remember(songs) { songs.takeLast(LOAD_MORE_BEFORE_END).map { it.entry.entryId } }
    LaunchedEffect(listState, lastEntryIds) {
        snapshotFlow { listState.layoutInfo.visibleItemsInfo.any { it.key in lastEntryIds } }.first { it }
        currentOnNearEnd()
    }
}

/** When a song was last played, or that there's no record of it and when it was added; both times in ms since the epoch */
@Composable
private fun lastPlayedLabel(playedAt: Long?, addedAt: Long): String = when {
    playedAt != null -> stringResource(R.string.song_last_played, longAgo(playedAt))
    addedAt > 0 -> stringResource(R.string.song_no_plays_added, longAgo(addedAt))
    else -> stringResource(R.string.song_no_plays)  // a favorite from before the app stored when it was added
}

/** How many times a song was played, as far as the play history goes back, or that there's no record of it */
@Composable
private fun timesPlayedLabel(count: Int): String =
    if (count > 0) pluralStringResource(R.plurals.song_times_played, count, count) else stringResource(R.string.song_no_plays)

/** Preview of [SongListView] */
@Composable @Preview
private fun SongListViewPreview(){
    val tab = Tab(tabId = "1", songId = "0", songName = "Long Time Ago", songGenre = "rock", artistName = "CoolGuyz", artistId = "1", versionsCount = 5, type = "Chords", version = 1, votes = 4, rating = 3.6, date = 1234, tonalityName = "C", difficulty = "expert", capo = 2, contributorUserName = "Joe Blow")
    val songs = List(2) { i -> PlaylistTab(tab, PlaylistEntry(entryId = i, playlistId = 1, tabId = tab.tabId, nextEntryId = null, prevEntryId = null, dateAdded = 1234, transpose = 0)) }

    AppTheme {
        SongListView(songs = songs, onNavigateToTab = {})
    }
}
