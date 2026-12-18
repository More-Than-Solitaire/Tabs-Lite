package com.gbros.tabslite.data.playlist

import kotlinx.serialization.Serializable
import kotlinx.serialization.SerializationException
import kotlinx.serialization.builtins.serializer
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.JsonTransformingSerializer
import kotlinx.serialization.json.intOrNull

/** A playlist with its entries, as written to and read from playlist backup files */
@Serializable
data class SelfContainedPlaylist(
    /** The playlist's [Playlist.playlistId] on the device that wrote the backup */
    val playlistId: Int,
    /** The playlist's title */
    val title: String,
    /** The playlist's description */
    val description: String,
    /** The exported [Playlist.userCreated], except that Favorites is written with false */
    val userCreated: Boolean,
    /** The playlist's entries, in playlist order */
    val entries: List<Entry>
) {
    constructor(playlist: Playlist, entries: List<Entry>): this(playlistId = playlist.playlistId, title = playlist.title, description = playlist.description, userCreated = playlist.userCreated, entries = entries)

    /** The list order is the playlist order */
    @Serializable
    data class Entry(@Serializable(with = TabIdSerializer::class) val tabId: String, val transpose: Int)

    /** Backups from before tab IDs had a source prefix wrote them as numbers */
    private object TabIdSerializer : JsonTransformingSerializer<String>(String.serializer()) {
        override fun transformDeserialize(element: JsonElement): JsonElement = when {
            element !is JsonPrimitive -> throw SerializationException("A tab ID must be text or a number")
            element.intOrNull != null -> JsonPrimitive(element.content)
            else -> element
        }
    }
}
