package com.gbros.tabslite.ui.common

import com.gbros.tabslite.data.history.SongPlays
import com.gbros.tabslite.data.playlist.PlaylistTab

/** The ways a song list can be sorted */
enum class SortBy {
    /** The songs the user added to the list last first, which Popular can't be sorted by */
    DateAdded,
    Name,
    ArtistName,
    Popularity,

    /** The songs last played longest ago first, which Popular can't be sorted by */
    NotPlayedRecently,

    /** The songs played the most times first, which Popular can't be sorted by */
    MostPlayed,

    /** The songs last submitted to Tabs Lite first, which only Popular can be sorted by: another list from the server rather than the same songs */
    NewlyAdded,

    /** The order the user put the songs in, which only a playlist's own screen can be sorted by */
    PlaylistOrder;

    /** Whether it needs a play history */
    val usesPlayHistory: Boolean get() = this == NotPlayedRecently || this == MostPlayed

    /** [songs] in this order. By when they were last played, one [plays] doesn't have counts from when it was added, so a new one isn't first. */
    fun sort(songs: List<PlaylistTab>, plays: SongPlays = SongPlays()): List<PlaylistTab> = when (this) {
        Name -> songs.sortedWith(compareBy(String.CASE_INSENSITIVE_ORDER) { it.tab.songName })
        Popularity -> songs.sortedByDescending { it.tab.votes }
        ArtistName -> songs.sortedWith(compareBy(String.CASE_INSENSITIVE_ORDER) { it.tab.artistName })
        DateAdded -> songs.sortedByDescending { it.entry.dateAdded }
        NotPlayedRecently -> songs.sortedWith(compareBy({ plays.lastPlayed(it.tab) ?: it.entry.dateAdded }, { it.entry.dateAdded }))
        MostPlayed -> songs.sortedWith(compareByDescending<PlaylistTab> { plays.count(it.tab) }.thenByDescending { plays.lastPlayed(it.tab) ?: it.entry.dateAdded })
        NewlyAdded, PlaylistOrder -> songs // already in the order of the server or the playlist
    }

    companion object {
        /** The ways Popular can be sorted */
        val FOR_POPULAR: List<SortBy> = listOf(NewlyAdded, Name, ArtistName, Popularity)

        /** The ways Favorites can be sorted, the default first, with the ones that need a play history only while a play history is kept */
        fun forFavorites(keepsPlayHistory: Boolean): List<SortBy> =
            entries.filter { it != NewlyAdded && it != PlaylistOrder && (keepsPlayHistory || !it.usesPlayHistory) }

        /** The ways a playlist can be sorted: its own order, which is the default, and those of Favorites */
        fun forPlaylist(keepsPlayHistory: Boolean): List<SortBy> = listOf(PlaylistOrder) + forFavorites(keepsPlayHistory)
    }
}
