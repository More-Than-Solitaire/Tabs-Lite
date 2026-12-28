package com.gbros.tabslite.data.playlist

import kotlinx.serialization.EncodeDefault
import kotlinx.serialization.ExperimentalSerializationApi
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.JsonObject

/** The contents of a backup file, which `BACKUP_FORMAT.md` describes; read with [PlaylistBackup] */
@OptIn(ExperimentalSerializationApi::class)
@Serializable
data class PlaylistFileExportType(
    /** The version of the format, raised only for a change that older versions of the app would read wrongly */
    @EncodeDefault val formatVersion: Int = FORMAT_VERSION,
    /** Favorites and the user's playlists */
    val playlists: List<SelfContainedPlaylist>,
    /** The settings, as [com.gbros.tabslite.data.SettingsBackup] writes them, or null if the user left them out */
    val settings: JsonObject? = null,
) {
    companion object {
        /** The version this app writes, and the newest it reads. A file without one is from before it was written, and is version 1. */
        const val FORMAT_VERSION: Int = 1
    }
}
