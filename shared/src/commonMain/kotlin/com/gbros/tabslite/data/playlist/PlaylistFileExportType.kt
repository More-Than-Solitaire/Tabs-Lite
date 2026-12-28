package com.gbros.tabslite.data.playlist

import com.gbros.tabslite.data.search.SavedSearchBackup
import com.gbros.tabslite.data.tag.TagBackup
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
    /** The user's tags with their songs; versions before tags ignore it */
    val tags: List<TagBackup> = emptyList(),
    /** The searches the user saved; versions before saved searches ignore it */
    val savedSearches: List<SavedSearchBackup> = emptyList(),
) {
    companion object {
        /** The version this app writes, and the newest it reads. A file without one is from before it was written, and is version 1. */
        const val FORMAT_VERSION: Int = 1
    }
}
