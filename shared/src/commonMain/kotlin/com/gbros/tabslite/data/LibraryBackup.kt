package com.gbros.tabslite.data

import com.gbros.tabslite.data.playlist.Playlist
import com.gbros.tabslite.data.playlist.PlaylistFileExportType
import com.gbros.tabslite.data.playlist.SelfContainedPlaylist
import com.gbros.tabslite.data.search.SavedSearchBackup
import com.gbros.tabslite.data.search.SavedSearchRepository
import com.gbros.tabslite.data.tab.Tab
import com.gbros.tabslite.data.tag.TagBackup
import com.gbros.tabslite.data.tag.TagRepository
import com.gbros.tabslite.utilities.AppLog
import com.gbros.tabslite.utilities.ErrorReports
import com.gbros.tabslite.utilities.TAG
import com.gbros.tabslite.utilities.UsageMetrics
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject

/**
 * Writes the user's playlists, tags, saved searches and settings as a backup file (`BACKUP_FORMAT.md`), and imports what
 * [com.gbros.tabslite.data.playlist.PlaylistBackup] read from one.
 */
class LibraryBackup(
    /** Reads the playlists' entries */
    private val dataAccess: DataAccess,
    /** Where imported playlists are made and their tabs downloaded */
    private val playlists: PlaylistRepository,
    /** Writes and restores the settings */
    private val settingsBackup: SettingsBackup,
    /** The user's tags */
    private val tags: TagRepository,
    /** The searches the user saved */
    private val savedSearches: SavedSearchRepository,
    /** Where imports run */
    private val scope: CoroutineScope,
) {
    /** Favorites, the user's playlists (not Popular), tags and saved searches, and the settings if [includeSettings], as the contents of a backup file */
    suspend fun export(includeSettings: Boolean): String {
        val favorites = Playlist(playlistId = Playlist.FAVORITES_PLAYLIST_ID, userCreated = false, title = DefaultData.FAVORITES_TITLE, dateCreated = 0, dateModified = 0, description = "")
        val playlists = (listOf(favorites) + dataAccess.getPlaylists()).map { playlist ->
            val entries = dataAccess.getOrderedEntriesInPlaylist(playlist.playlistId).map { SelfContainedPlaylist.Entry(it.tabId, it.transpose) }
            SelfContainedPlaylist(playlist, entries)
        }
        return Json.encodeToString(PlaylistFileExportType(playlists = playlists, settings = if (includeSettings) settingsBackup.export() else null, tags = tags.export(), savedSearches = savedSearches.export()))
    }

    /**
     * With [waitingForInternet], the tabs were added and are downloaded once the internet is back. With [settingsNeedPro],
     * some of the backup's settings weren't restored because they need Tabs Lite Pro.
     */
    data class ImportResult(val failedPlaylists: Int, val waitingForInternet: Boolean, val settingsNeedPro: Boolean = false)

    /** Where importing a backup stands */
    sealed interface ImportStatus {
        /** No import is running, or the last one's outcome has been shown */
        data object Idle : ImportStatus

        /** [progress] is from 0 to 1 */
        data class Running(val progress: Float) : ImportStatus
        /** The import finished with [result] */
        data class Finished(val result: ImportResult) : ImportStatus
        /** The import stopped because of an unexpected error */
        data object Failed : ImportStatus
    }

    /** Backs [status] */
    private val _status = MutableStateFlow<ImportStatus>(ImportStatus.Idle)

    /** The import runs in the app's scope, so this outlives the screen that started it */
    val status: StateFlow<ImportStatus> = _status.asStateFlow()

    /**
     * In the app's scope, so it carries on when the screen that started it closes or the screen
     * turns off. Does nothing if an import is already running. Restores [settings] too, unless it's null, and adds [tags] and [searches] to the user's.
     */
    fun startImport(playlists: List<SelfContainedPlaylist>, settings: JsonObject? = null, tags: List<TagBackup> = emptyList(), searches: List<SavedSearchBackup> = emptyList()) {
        var started = false
        _status.update { current ->
            started = current !is ImportStatus.Running
            if (started) ImportStatus.Running(0f) else current
        }
        if (!started) return

        scope.launch {
            _status.value = try {
                // first: the playlists may wait a long time for the network, and the user may change settings meanwhile
                val settingsNeedPro = settings != null && settingsBackup.restore(settings)
                val result = importAll(playlists, tags, searches) { progress -> _status.value = ImportStatus.Running(progress) }
                    .copy(settingsNeedPro = settingsNeedPro)
                // pause at 100% for a moment before the progress goes away
                _status.value = ImportStatus.Running(1f)
                delay(700)
                UsageMetrics.playlistImportFinished(UsageMetrics.Outcome.SUCCESS)
                ImportStatus.Finished(result)
            } catch (ex: CancellationException) {
                throw ex
            } catch (ex: Exception) {
                ErrorReports.unexpected(TAG, "Unexpected error during playlist import: ${ex.message}", ex, "playlist.import")
                UsageMetrics.playlistImportFinished(UsageMetrics.Outcome.ERROR)
                ImportStatus.Failed
            }
        }
    }

    /** So the outcome isn't shown again */
    fun onOutcomeShown() {
        _status.update { if (it is ImportStatus.Finished || it is ImportStatus.Failed) ImportStatus.Idle else it }
    }

    /**
     * While the system blocks the app's network access (e.g. the screen is off), this waits for it
     * to come back rather than giving up. [onProgressChange] gets 0 to 1.
     */
    private suspend fun importAll(
        playlists: List<SelfContainedPlaylist>, tags: List<TagBackup>, searches: List<SavedSearchBackup>, onProgressChange: (progress: Float) -> Unit,
    ): ImportResult {
        this.playlists.startMissingTabDownloads() // in case the background work hasn't started

        // at least 1 so a backup of only empty playlists doesn't divide by zero
        val totalEntries = playlists.sumOf { it.entries.size }.coerceAtLeast(1).toFloat()
        var entriesDone = 0
        var failedPlaylists = 0
        val importedTabIds = this.tags.import(tags).toMutableSet()
        savedSearches.import(searches)

        for (playlist in playlists) {
            try {
                importedTabIds += import(playlist) { onProgressChange(++entriesDone / totalEntries * ADDING_ENTRIES_PROGRESS) }
            } catch (ex: CancellationException) {
                throw ex
            } catch (ex: Exception) {
                failedPlaylists++
                // not the title: the user wrote it
                ErrorReports.unexpected(TAG, "Import of playlist ${playlist.playlistId} failed: ${ex.message}", ex, "playlist.import")
            }
        }

        val waitingForInternet = this.playlists.awaitMissingTabDownloads(importedTabIds) { progress ->
            onProgressChange(ADDING_ENTRIES_PROGRESS + progress * (1 - ADDING_ENTRIES_PROGRESS))
        }
        if (waitingForInternet) AppLog.i(TAG, "Playlist import completed without internet access.")
        return ImportResult(failedPlaylists, waitingForInternet)
    }

    /** Tabs already in Favorites aren't added to it again. Returns the IDs of the tabs added. */
    private suspend fun import(playlist: SelfContainedPlaylist, onEntryAdded: () -> Unit): List<String> {
        // backups from before tab IDs had a source prefix only have numbers; those are all UG tabs
        val compatibilityMode = playlist.entries.none { entry -> entry.tabId.contains(LETTER_OR_DASH) }
        val entries = if (compatibilityMode) playlist.entries.map { it.copy(tabId = Tab.UG_ID_PREFIX + it.tabId) } else playlist.entries

        val (targetPlaylistId, entriesToImport) = if (playlist.playlistId == Playlist.FAVORITES_PLAYLIST_ID) {
            val currentFavorites = dataAccess.getAllEntriesInPlaylist(Playlist.FAVORITES_PLAYLIST_ID).map { it.tabId }.toSet()
            Playlist.FAVORITES_PLAYLIST_ID to entries.filter { it.tabId !in currentFavorites }
        } else {
            playlists.insertPlaylist(playlist.title, playlist.description, playlist.userCreated) to entries
        }

        entriesToImport.forEach { entry ->
            playlists.addToPlaylist(targetPlaylistId, entry.tabId, entry.transpose)
            onEntryAdded()
        }
        return entriesToImport.map { it.tabId }
    }

    private companion object {
        /** A character no tab ID had before IDs got a source prefix, when they were all numbers */
        val LETTER_OR_DASH = Regex("[A-Za-z\\-]")

        /** The share of an import's progress taken by adding the entries; downloading their tabs is the rest */
        const val ADDING_ENTRIES_PROGRESS = 0.4f
    }
}
