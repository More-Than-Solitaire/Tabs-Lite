package com.gbros.tabslite.data.playlist

import com.gbros.tabslite.data.DataAccess
import com.gbros.tabslite.data.TabRepository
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

    /**
     * Imports this instance of [SelfContainedPlaylist] to the database. If this [playlistId] is equal to [Playlist.FAVORITES_PLAYLIST_ID], skips any duplicate entries
     */
    suspend fun importToDatabase(dataAccess: DataAccess, tabRepository: TabRepository, onProgressChange: (progress: Float) -> Unit = {}) {
        // if any of the tabIds are prefixed or contain a non-numeric character we don't need to worry about compatibility
        val compatibilityMode = !entries.any { e -> e.tabId.contains(Regex("[A-Za-z\\-]")) }
        val entries = if (compatibilityMode) {
            // prefix the entries for the new database style
            entries.map { entry -> entry.copy(tabId = "7567-${entry.tabId}") }
        } else {
            entries
        }

        var currentlyImportedEntries = 0f
        if (playlistId == Playlist.FAVORITES_PLAYLIST_ID) {
            // get current favorite tabs (to not reimport tabs that are already favorite tabs)
            val currentFavorites = dataAccess.getAllEntriesInPlaylist(Playlist.FAVORITES_PLAYLIST_ID)
            val entriesToImport = entries.filter { e -> currentFavorites.all { currentFav -> e.tabId != currentFav.tabId } }
            for (entry in entriesToImport) {  // don't double-import favorites
                currentlyImportedEntries++
                onProgressChange((currentlyImportedEntries / entriesToImport.size.toFloat()) * 0.4f) // the 0.4f constant makes the import from file part take 40% of the progress, leaving 60% for the fetch from internet below
                dataAccess.appendToPlaylist(playlistId, entry.tabId, entry.transpose)
            }
        } else {
            val newPlaylistID = dataAccess.upsert(
                Playlist(userCreated = userCreated, title = title, dateCreated = System.currentTimeMillis(), dateModified = System.currentTimeMillis(), description = description))
            for (entry in entries) {
                currentlyImportedEntries++
                onProgressChange((currentlyImportedEntries / entries.size.toFloat()) * 0.4f) // the 0.4f constant makes the import from file part take 40% of the progress, leaving 60% for the fetch from internet below
                dataAccess.appendToPlaylist(newPlaylistID.toInt(), entry.tabId, entry.transpose)
            }
        }

        // ensure all entries are downloaded locally
        tabRepository.downloadMissingPlaylistTabs(playlistId) { progress -> onProgressChange(0.4f + (progress * 0.6f)) } // 0.4f is the progress already taken above, 0.6f makes this step take 60% of the progress
    }
}
