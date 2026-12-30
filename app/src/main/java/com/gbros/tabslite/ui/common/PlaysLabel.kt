package com.gbros.tabslite.ui.common

import androidx.compose.runtime.Composable
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import com.gbros.tabslite.R
import com.gbros.tabslite.data.playlist.PlaylistTab

/** What [song] says about its plays in a list sorted by them ([SongListUiState.lastPlayed], [SongListUiState.timesPlayed]), or null if both are null */
@Composable
fun playsLabel(song: PlaylistTab, lastPlayed: Map<String, Long>?, timesPlayed: Map<String, Int>?): String? =
    lastPlayed?.let { lastPlayedLabel(it[song.tab.tabId], song.entry.dateAdded) } ?: timesPlayed?.let { timesPlayedLabel(it[song.tab.tabId] ?: 0) }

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
