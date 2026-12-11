package com.gbros.tabslite.data.playlist

/**
 * How many tabs a playlist (or Favorites) has, for usage metrics
 */
data class PlaylistSize(
    val playlistId: Int,
    val hasDescription: Boolean,
    val tabCount: Int,
) {
    val isFavorites: Boolean get() = playlistId == Playlist.FAVORITES_PLAYLIST_ID
}

/**
 * Which of the user's lists a tab is in
 *
 * @param inPlaylist Whether it's in any user playlist (not counting Favorites or Popular)
 */
data class TabMembership(
    val inFavorites: Boolean,
    val inPlaylist: Boolean,
)
