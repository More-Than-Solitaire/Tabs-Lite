package com.gbros.tabslite.data.playlist

import com.gbros.tabslite.data.SettingsBackup
import kotlinx.serialization.SerializationException
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.decodeFromJsonElement
import kotlinx.serialization.json.longOrNull

/** Reports why a backup can't be imported, so the user can be told instead of the import silently doing nothing. */
object PlaylistBackup {

    /** So a backup from a newer version that only adds fields still imports */
    private val lenientJson = Json { ignoreUnknownKeys = true }

    /** The outcome of [read]: what there is to import, or why there's nothing */
    sealed interface ReadResult {
        /**
         * [playlists] excludes the Top Tabs playlist, which is never imported. [settings] is null if the file has none
         * this version knows; each one is checked as it's restored.
         */
        data class Success(val playlists: List<SelfContainedPlaylist>, val settings: JsonObject? = null) : ReadResult {
            /** Whether there are playlists to import. Every export contains a Favorites playlist, so an empty one doesn't count. */
            val hasPlaylists: Boolean
                get() = playlists.any { it.playlistId != Playlist.FAVORITES_PLAYLIST_ID || it.entries.isNotEmpty() }
        }

        /** The file is empty, or couldn't be read at all */
        data object Empty : ReadResult

        /** The file isn't JSON, or is JSON without a `playlists` array or a format version */
        data object NotABackup : ReadResult

        /** The file looks like a backup but its playlists couldn't be decoded */
        data object Unreadable : ReadResult

        /** A newer version of the app wrote the file, in a format this one can't read */
        data object NewerVersion : ReadResult
    }

    /** Reads a backup file's text; null or blank text is [ReadResult.Empty] */
    fun read(fileContent: String?): ReadResult {
        if (fileContent.isNullOrBlank()) return ReadResult.Empty

        val root: JsonElement = try {
            Json.parseToJsonElement(fileContent)
        } catch (_: SerializationException) {
            return ReadResult.NotABackup
        }
        if (root !is JsonObject) return ReadResult.NotABackup

        val version = (root["formatVersion"] as? JsonPrimitive)?.longOrNull
        // before looking at anything else, which may have changed
        if (version != null && version > PlaylistFileExportType.FORMAT_VERSION) return ReadResult.NewerVersion

        val playlistsJson = root["playlists"]
        // only a file with a version can leave the playlists out: other JSON files could have settings too
        if (playlistsJson !is JsonArray && (playlistsJson != null || version == null)) return ReadResult.NotABackup

        return try {
            val playlists = playlistsJson?.let { lenientJson.decodeFromJsonElement<List<SelfContainedPlaylist>>(it) }.orEmpty()
            ReadResult.Success(
                playlists = playlists.filter { it.playlistId != Playlist.TOP_TABS_PLAYLIST_ID },
                settings = (root["settings"] as? JsonObject)?.takeIf(SettingsBackup::hasSettings),
            )
        } catch (_: IllegalArgumentException) {  // includes SerializationException
            ReadResult.Unreadable
        }
    }
}
