package com.gbros.tabslite.ui.create

import com.gbros.tabslite.LoadingState
import com.gbros.tabslite.data.tab.SongGenre

/**
 * A song a new tab can be written for, as the song picker lists it
 */
data class SongChoice(val songId: String, val songName: String, val artistName: String)

/**
 * What's known about the artist typed for a new song
 */
enum class ArtistMatch {
    /** Nothing typed yet, or it couldn't be looked up (it's looked up again when the tab is submitted) */
    Unknown,

    /** Being looked up */
    Checking,

    /** An artist with exactly this name exists, and the song is added to them */
    Existing,

    /** No artist has this name yet, so one is added along with the song when the tab is submitted */
    New,
}

/**
 * What the song picker sheet shows: songs found for what the user typed, and the new song they can describe
 * instead. Nothing is written until the tab is submitted, so a song and artist are only added along with a tab.
 */
data class SongPickerState(
    /**
     * What was searched for, as last reported with [CreateTabActions.songQueryUpdated]. The sheet keeps what its
     * field shows itself, and takes this again when [revision] goes up.
     */
    val query: String = "",

    /**
     * The songs found for [query]
     */
    val results: List<SongChoice> = emptyList(),

    /**
     * Progress of searching for [query]; [LoadingState.NotStarted] until there's enough to search for
     */
    val searchState: LoadingState = LoadingState.NotStarted,

    /**
     * The new song's name and artist, as last reported with [CreateTabActions.newSongUpdated]
     */
    val newSongName: String = "",
    val newSongArtist: String = "",
    val newSongGenre: SongGenre = SongGenre.Other,

    /**
     * Whether [newSongArtist] is an artist that exists or one that will be added
     */
    val artistMatch: ArtistMatch = ArtistMatch.Unknown,

    /**
     * Goes up when the ViewModel filled in [query] or the new song itself (from an imported file), so the sheet's
     * fields show it
     */
    val revision: Int = 0,
) {
    /**
     * Whether the new song has a name and an artist, so it can be picked
     */
    val canPickNewSong: Boolean get() = newSongName.isNotBlank() && newSongArtist.isNotBlank()
}
