package com.gbros.tabslite.ui.create

import com.gbros.tabslite.LoadingState
import com.gbros.tabslite.data.tab.SongGenre

data class SongChoice(val songId: String, val songName: String, val artistName: String)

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
    val results: List<SongChoice> = emptyList(),

    /** [LoadingState.NotStarted] until there's enough to search for */
    val searchState: LoadingState = LoadingState.NotStarted,
    val newSongName: String = "",
    val newSongArtist: String = "",
    val newSongGenre: SongGenre = SongGenre.Other,
    val artistMatch: ArtistMatch = ArtistMatch.Unknown,

    /** Goes up when the ViewModel filled in [query] or the new song itself, so the sheet's fields show it */
    val revision: Int = 0,
) {
    val canPickNewSong: Boolean get() = newSongName.isNotBlank() && newSongArtist.isNotBlank()
}
