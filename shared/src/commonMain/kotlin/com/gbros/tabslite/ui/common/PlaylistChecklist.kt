package com.gbros.tabslite.ui.common

import com.gbros.tabslite.data.playlist.Playlist
import com.gbros.tabslite.data.playlist.lastChangedFirst

/** The user's own playlists with which of them have a song, or several picked together, to tick and untick */
data class PlaylistChecklistUiState(
    /** The playlists offered (never Favorites or Popular), last changed first */
    val playlists: List<Playlist> = emptyList(),
    /** The IDs of the playlists that have every one of the songs */
    val withAll: Set<Int> = emptySet(),
    /** The IDs of the playlists that have some of the songs, but not all */
    val withSome: Set<Int> = emptySet(),
) {
    companion object {
        /** The checklist of [playlists] for the songs [tabIds], given the tabs [inPlaylists] has for each playlist ID */
        fun of(playlists: List<Playlist>, tabIds: Set<String>, inPlaylists: Map<Int, Set<String>>): PlaylistChecklistUiState {
            val counts = playlists.associate { playlist -> playlist.playlistId to tabIds.count { it in inPlaylists[playlist.playlistId].orEmpty() } }
            return PlaylistChecklistUiState(
                playlists = playlists.lastChangedFirst(),
                withAll = counts.filterValues { it > 0 && it == tabIds.size }.keys,
                withSome = counts.filterValues { it > 0 && it < tabIds.size }.keys,
            )
        }
    }
}

/** What to say after songs were added to the playlists [add] and removed from the playlists [remove] */
internal fun playlistsChangedMessage(add: List<Playlist>, remove: List<Playlist>): UserMessage = when {
    add.size == 1 && remove.isEmpty() -> UserMessage(Message.SongsAddedToPlaylist, listOf(add.single().title))
    remove.size == 1 && add.isEmpty() -> UserMessage(Message.SongsRemovedFromPlaylist, listOf(remove.single().title))
    else -> UserMessage(Message.PlaylistsChanged)
}
