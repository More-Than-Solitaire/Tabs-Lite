package com.gbros.tabslite.data

import com.gbros.tabslite.data.playlist.Playlist

/**
 * The rows every install needs: the Favorites and Popular playlists. Inserted on every launch;
 * rows that already exist are left alone. (Settings need no rows: a missing one means its default,
 * see [Settings].)
 */
object DefaultData {
    /**
     * Create the Favorites and Popular playlists if they don't exist
     */
    suspend fun insert(dataAccess: DataAccess) {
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
