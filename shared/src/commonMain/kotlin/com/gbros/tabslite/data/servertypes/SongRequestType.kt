package com.gbros.tabslite.data.servertypes

import kotlinx.serialization.Serializable

/** A `songs` document's fields, as sent by [com.gbros.tabslite.utilities.TabsBackend.createSong] and fetched by `fetchSongDetails` */
@Serializable
data class SongRequestType(
    /** The song's document ID; empty until the song is created */
    var song_id: String = "",
    /** The song's name */
    var song_name: String = "",
    /** The name of the song's artist */
    var artist_name: String = "",
    /** The artist's document ID */
    var artist_id: String = "",
    /** The song's genre, as text */
    var song_genre: String = "",
    /** Not used by the app beyond copying it; new songs are sent with 0 */
    var total_votes: Int = 0,
    /** Not used by the app beyond copying it; new songs are sent with 0 */
    var versions_count: Int = 0,
    /** The song's review status; new songs are sent as "pending" */
    var status: String = "pending",
    /** The uid of the user who created the song; songs from app 4.2.0 and older have none */
    var created_by: String = "",
)
