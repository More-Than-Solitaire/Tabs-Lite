package com.gbros.tabslite.data.playlist

import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject

/** The contents of a playlist backup file */
@Serializable
data class PlaylistFileExportType(val playlists: List<SelfContainedPlaylist>) {
    companion object {
        /** So a backup from a newer version that only adds fields still imports */
        private val lenientJson = Json { ignoreUnknownKeys = true }

        /** @throws IllegalArgumentException if it isn't a backup this version can read */
        fun parse(root: JsonObject): PlaylistFileExportType = lenientJson.decodeFromJsonElement(serializer(), root)
    }
}
