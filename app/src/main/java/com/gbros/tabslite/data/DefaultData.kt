package com.gbros.tabslite.data

import com.gbros.tabslite.data.chord.Instrument
import com.gbros.tabslite.data.playlist.Playlist
import com.gbros.tabslite.view.playlists.PlaylistsSortBy
import com.gbros.tabslite.view.songlist.SortBy

/**
 * The rows every install needs: default preferences and the Favorites and Popular playlists.
 * Inserted on every launch; rows that already exist are left alone.
 */
object DefaultData {
    /**
     * Insert the default preferences and playlists
     */
    suspend fun insert(dataAccess: DataAccess) {
        insertDefaultPreferences(dataAccess)
        insertDefaultPlaylists(dataAccess)
    }

    /**
     * set default preferences if they aren't already set
     */
    suspend fun insertDefaultPreferences(dataAccess: DataAccess) {
        // one batched insert rather than a transaction per preference
        dataAccess.insertPreferences(listOf(
            Preference(Preference.FAVORITES_SORT, SortBy.DateAdded.name),
            Preference(Preference.POPULAR_SORT, SortBy.Popularity.name),
            Preference(Preference.PLAYLIST_SORT, PlaylistsSortBy.Name.name),
            Preference(Preference.AUTOSCROLL_DELAY, .5f.toString()),
            Preference(Preference.INSTRUMENT, Instrument.Guitar.name),
            Preference(Preference.USE_FLATS, false.toString()),
            Preference(Preference.APP_THEME, ThemeSelection.System.name),
            Preference(Preference.PIN_CHORDS, false.toString()),
            Preference(Preference.FONT_STYLE, FontStyle.Modern.name),
            Preference(Preference.PAGE_TURNER_MODE, PageTurnerMode.Autoscroll.name),
        ))
    }

    /**
     * create favorites and popular tabs playlists if they don't exist
     */
    suspend fun insertDefaultPlaylists(dataAccess: DataAccess) {
        dataAccess.insert(Playlist(
            playlistId = Playlist.TOP_TABS_PLAYLIST_ID,
            userCreated = false,
            title = "Popular",
            dateCreated = System.currentTimeMillis(),
            dateModified = System.currentTimeMillis(),
            description = "Popular tabs amongst users globally"
        ))
        dataAccess.insert(Playlist(
            playlistId = Playlist.FAVORITES_PLAYLIST_ID,
            userCreated = true,
            title = "Favorites",
            dateCreated = System.currentTimeMillis(),
            dateModified = System.currentTimeMillis(),
            description = "Your favorite tabs, stored offline for easy access"
        ))
    }
}
