package com.gbros.tabslite.data.playlist

import kotlinx.serialization.SerializationException
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject

/** Reports why a backup can't be imported, so the user can be told instead of the import silently doing nothing. */
object PlaylistBackup {

    /** The outcome of [read]: the playlists to import, or why there are none */
    sealed interface ReadResult {
        /** [playlists] excludes the Top Tabs playlist, which is never imported. */
        data class Success(val playlists: List<SelfContainedPlaylist>) : ReadResult {
            /** Every export contains a Favorites playlist, so an empty one doesn't count. */
            val hasContent: Boolean
                get() = playlists.any { it.playlistId != Playlist.FAVORITES_PLAYLIST_ID || it.entries.isNotEmpty() }
        }

        /** The file is empty, or couldn't be read at all */
        data object Empty : ReadResult

        /** The file isn't JSON, or is JSON without a `playlists` array */
        data object NotABackup : ReadResult

        /** The file looks like a backup but its playlists couldn't be decoded, e.g. a newer version changed the format */
        data object Unreadable : ReadResult
    }

    /** Reads a backup file's text; null or blank text is [ReadResult.Empty] */
    fun read(fileContent: String?): ReadResult {
        if (fileContent.isNullOrBlank()) return ReadResult.Empty

        val root: JsonElement = try {
            Json.parseToJsonElement(fileContent)
        } catch (_: SerializationException) {
            return ReadResult.NotABackup
        }
        if (root !is JsonObject || root["playlists"] !is JsonArray) return ReadResult.NotABackup

        return try {
            val playlists = PlaylistFileExportType.parse(root).playlists
            ReadResult.Success(playlists.filter { it.playlistId != Playlist.TOP_TABS_PLAYLIST_ID })
        } catch (_: IllegalArgumentException) {  // includes SerializationException
            ReadResult.Unreadable
        }
    }
}
