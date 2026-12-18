package com.gbros.tabslite.data.playlist

/** How many tabs a playlist has, for usage metrics ([com.gbros.tabslite.data.DataAccess.getPlaylistSizes]) */
data class PlaylistSize(
    /** The playlist's [Playlist.playlistId] */
    val playlistId: Int,
    /** Whether the description has anything but spaces */
    val hasDescription: Boolean,
    /** Number of entries in the playlist */
    val tabCount: Int,
) {
    /** Whether this is Favorites */
    val isFavorites: Boolean get() = playlistId == Playlist.FAVORITES_PLAYLIST_ID
}

/** [inPlaylist] doesn't count Favorites or Popular */
data class TabMembership(
    /** Whether the tab is in Favorites */
    val inFavorites: Boolean,
    /** Whether the tab is in any of the user's own playlists */
    val inPlaylist: Boolean,
)
