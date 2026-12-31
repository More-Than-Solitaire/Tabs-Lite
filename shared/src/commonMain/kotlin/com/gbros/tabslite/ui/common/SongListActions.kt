package com.gbros.tabslite.ui.common

import com.gbros.tabslite.data.filter.FilterValue
import com.gbros.tabslite.data.playlist.Playlist
import com.gbros.tabslite.data.tag.TagRepository

/** What the user can do with the filter of a list of songs or playlists */
interface SongFilterActions {
    /** Opens the filter, with nothing picked or typed */
    fun openFilter() {}
    /** Closes the filter, which shows everything again */
    fun closeFilter() {}
    /** The user changed the text to find */
    fun setFilterText(text: String) {}
    /** Picks a value to filter by, or unpicks it */
    fun toggleFilter(value: FilterValue) {}
    /** Unpicks every value and empties the text, leaving the filter open */
    fun clearFilter() {}
}

/** What the user can do on a screen whose songs can be picked (see [SongSelection]) */
interface SongSelectionActions {
    /** Picks the song in a playlist entry, or unpicks it */
    fun toggleSongSelected(entryId: Int) {}
    /** Picks the songs in these playlist entries too */
    fun selectSongs(entryIds: Collection<Int>) {}
    /** Unpicks every song */
    fun clearSongSelection() {}
    /** Creates a playlist from the picked songs' checklist, which then shows in it */
    fun createPlaylistForSelectedSongs(title: String, description: String) {}
    /** Adds the picked songs to some playlists and removes them from others */
    fun changeSelectedSongsPlaylists(add: List<Playlist>, remove: List<Playlist>) {}
    /** Adds tags to the picked songs and removes others from them */
    fun changeSelectedSongsTags(change: TagRepository.Change) {}
    /** Adds the picked songs that aren't in Favorites yet to it */
    fun addSelectedSongsToFavorites() {}
    /** Removes the picked songs from the list they're in */
    fun removeSelectedSongs() {}
}
