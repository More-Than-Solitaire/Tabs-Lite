package com.gbros.tabslite.data.playlist

data class PlaylistSize(
    val playlistId: Int,
    val hasDescription: Boolean,
    val tabCount: Int,
) {
    val isFavorites: Boolean get() = playlistId == Playlist.FAVORITES_PLAYLIST_ID
}

/** [inPlaylist] doesn't count Favorites or Popular */
data class TabMembership(
    val inFavorites: Boolean,
    val inPlaylist: Boolean,
)
