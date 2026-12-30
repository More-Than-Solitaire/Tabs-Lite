package com.gbros.tabslite.ui.common

import com.gbros.tabslite.LoadingState
import com.gbros.tabslite.data.playlist.PlaylistTab

/** The songs that can still be fetched for the end of a list */
data class MoreSongsUiState(
    /** [LoadingState.Loading] while they're being fetched, [LoadingState.Error] if that failed, otherwise [LoadingState.NotStarted] */
    val loadingState: LoadingState = LoadingState.NotStarted,
    /**
     * Whether to fetch them as the user nears the end of the list. If not, there's a button for it: they don't go at the end, so the
     * user would stay there and fetch every page.
     */
    val loadsAtEnd: Boolean = true,
)

/** A list of songs that can be sorted: Favorites, Popular or a playlist's */
data class SongListUiState(
    /** The songs, sorted by [sortBy] */
    val songs: List<PlaylistTab> = emptyList(),
    /** The order the songs are in */
    val sortBy: SortBy = SortBy.DateAdded,
    /** The orders the user can pick */
    val sortOptions: List<SortBy> = SortBy.FOR_POPULAR,
    /**
     * When each song was last played, by its tab's ID, in ms since the epoch, without the songs there's no record of; null unless
     * they're sorted by it. It's up to date, while the songs stay where they are for a while after they're played.
     */
    val lastPlayed: Map<String, Long>? = null,
    /** How many times each song was played, by its tab's ID, also 0; null unless they're sorted by it. It's up to date, as [lastPlayed] is. */
    val timesPlayed: Map<String, Int>? = null,
    /** What the user narrows [songs] down with, or null while they aren't */
    val filter: SongFilterUiState? = null,
    /** Every song in the list, whether or not it matches [filter] */
    val allSongs: List<PlaylistTab> = songs,
    /** What can still be fetched, which only Popular has, and has while [songs] is empty if it's the newly added ones; null if that's nothing */
    val more: MoreSongsUiState? = null,

    /** The list hasn't been read yet, so the screen shows nothing rather than an empty list */
    val isLoading: Boolean = false,
) {
    /** Whether the list has been read and has no songs */
    val isEmpty: Boolean get() = !isLoading && allSongs.isEmpty()
}
