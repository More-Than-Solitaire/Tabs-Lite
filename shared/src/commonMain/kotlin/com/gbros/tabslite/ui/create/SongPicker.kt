package com.gbros.tabslite.ui.create

import com.gbros.tabslite.LoadingState
import com.gbros.tabslite.data.tab.SongGenre

/** A song a new tab can be written for, as the song picker lists it */
data class SongChoice(val songId: String, val songName: String, val artistName: String)

/** What's known about the artist typed for a new song */
enum class ArtistMatch {
    /** Nothing typed yet, or it couldn't be looked up (it's looked up again when the tab is submitted) */
    Unknown,
    Checking,
    Existing,
    New,
}

/** Nothing is written until the tab is submitted, so a song and artist are only added along with a tab. */
data class SongPickerState(
    /** The sheet keeps what its field shows itself, and takes this again when [revision] goes up. */
    val query: String = "",
    /** The songs found for [query] */
    val results: List<SongChoice> = emptyList(),

    /** [LoadingState.NotStarted] until there's enough to search for */
    val searchState: LoadingState = LoadingState.NotStarted,
    /** The name of the new song the user can describe instead of picking one found */
    val newSongName: String = "",
    /** The new song's artist */
    val newSongArtist: String = "",
    /** The new song's genre; [SongGenre.Other] until one is picked */
    val newSongGenre: SongGenre = SongGenre.Other,
    /** Whether [newSongArtist] is an existing artist or a new one, once it's been looked up */
    val artistMatch: ArtistMatch = ArtistMatch.Unknown,

    /** Goes up when the ViewModel filled in [query] or the new song itself, so the sheet's fields show it */
    val revision: Int = 0,
) {
    /** Whether the new song has a name, an artist and a genre, so it can be picked */
    val canPickNewSong: Boolean get() = newSongName.isNotBlank() && newSongArtist.isNotBlank() && newSongGenre != SongGenre.Other
}
