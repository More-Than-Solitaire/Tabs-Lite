package com.gbros.tabslite.data.playlist

import kotlinx.serialization.Serializable

/**
 * A playlist with its entries, as written to and read from playlist backup files
 */
@Serializable
data class SelfContainedPlaylist(
    val playlistId: Int,
    val title: String,
    val description: String,
    val userCreated: Boolean,
    val entries: List<Entry>
) {
    constructor(playlist: Playlist, entries: List<Entry>): this(playlistId = playlist.playlistId, title = playlist.title, description = playlist.description, userCreated = playlist.userCreated, entries = entries)

    /**
     * A tab in the playlist, without ordering information (the list order is the playlist order)
     */
    @Serializable
    data class Entry(val tabId: String, val transpose: Int)
}
