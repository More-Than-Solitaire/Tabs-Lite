package com.gbros.tabslite.data

import com.gbros.tabslite.data.playlist.PlaylistEntry
import com.gbros.tabslite.data.tab.Tab
import com.gbros.tabslite.data.tab.TabContent
import com.gbros.tabslite.data.tab.TabFile
import com.gbros.tabslite.data.tab.TabFileFormat
import com.gbros.tabslite.data.tab.TabFileNames
import com.gbros.tabslite.ui.tab.TabPdfWriter
import com.gbros.tabslite.utilities.AppLog
import com.gbros.tabslite.utilities.DocumentFiles
import com.gbros.tabslite.utilities.DocumentFolders
import com.gbros.tabslite.utilities.ErrorReports
import com.gbros.tabslite.utilities.TAG
import com.gbros.tabslite.utilities.TabsBackend
import com.gbros.tabslite.utilities.UsageMetrics
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.flow.updateAndGet
import kotlinx.coroutines.launch

/** What a playlist can be exported as */
enum class PlaylistExportFormat(
    /** The format of each tab's file, or null for one file listing the songs */
    val tabFormat: TabFileFormat?,
) {
    /** A PDF for each tab */
    Pdf(TabFileFormat.Pdf),

    /** A ChordPro file for each tab */
    ChordPro(TabFileFormat.ChordPro),

    /** A text file with Ultimate Guitar's markup for each tab */
    UltimateGuitar(TabFileFormat.UltimateGuitar),

    /** A plain text file for each tab */
    PlainText(TabFileFormat.PlainText),

    /** One text file with a line for each song: its title and artist */
    SongList(null),
}

/** Where exporting a playlist stands */
data class PlaylistExportState(
    /** What it's doing */
    val stage: Stage = Stage.Idle,
    /** What the playlist is exported as */
    val format: PlaylistExportFormat = PlaylistExportFormat.Pdf,
    /** The playlist's title */
    val playlistTitle: String = "",
    /** How many songs the playlist has */
    val songCount: Int = 0,
    /** How many songs were exported, or failed */
    val doneCount: Int = 0,
    /** How many songs were exported */
    val exportedCount: Int = 0,
    /** The songs that couldn't be exported; one whose name isn't known is an empty text */
    val failedSongs: List<String> = emptyList(),
    /** The user stopped the export, which ends after the song it's on */
    val isCancelled: Boolean = false,
    /** A song couldn't be downloaded because there's no internet connection */
    val isOffline: Boolean = false,
    /** The file couldn't be written, or the folder for the files couldn't be created, so nothing was exported */
    val couldNotWrite: Boolean = false,
) {
    /** The steps of an export */
    enum class Stage {
        /** Nothing is being exported */
        Idle,

        /** Writing the files */
        Running,

        /** Done, or ended early */
        Finished,
    }
}

/**
 * Exports a playlist's tabs, in the playlist's order and transposed as they're saved in it. It runs in the app's scope,
 * so it carries on when the screen closes.
 */
class PlaylistExporter(
    /** Writes the files */
    private val documents: DocumentFiles,
    /** Creates the folder and the files in it */
    private val folders: DocumentFolders,
    /** Loads the tabs, downloading the ones that aren't yet */
    private val tabs: TabRepository,
    /** The playlist's songs */
    private val playlists: PlaylistRepository,
    /** How the user has chords shown, which exports follow */
    private val settings: SettingsRepository,
    /** Whether the account has Pro, for how chords are simplified, and who's signed in */
    private val account: AccountRepository,
    /** Writes a tab as a PDF */
    private val pdfWriter: TabPdfWriter,
    /** Runs the export on background threads */
    private val scope: CoroutineScope,
) {
    /** Backs [state] */
    private val _state = MutableStateFlow(PlaylistExportState())

    /** Where the export stands */
    val state: StateFlow<PlaylistExportState> = _state.asStateFlow()

    /**
     * Exports the playlist to [destination]: for [PlaylistExportFormat.SongList] a file, and for the others a folder, where a
     * new folder named after the playlist gets a file for each tab. Does nothing during another export.
     */
    fun start(playlistId: Int, format: PlaylistExportFormat, destination: String) {
        var started = false
        _state.update { current ->
            started = current.stage != PlaylistExportState.Stage.Running
            if (started) PlaylistExportState(PlaylistExportState.Stage.Running, format) else current
        }
        if (!started) return
        scope.launch {
            try {
                export(playlistId, format, destination)
            } catch (ex: CancellationException) {
                throw ex
            } catch (ex: Exception) {
                ErrorReports.unexpected(TAG, "Unexpected error exporting a playlist", ex, "playlist.export_songs", ErrorReports.tags("format" to format))
                _state.update { it.copy(couldNotWrite = true) }
            }
            val ended = _state.updateAndGet { it.copy(stage = PlaylistExportState.Stage.Finished) }
            UsageMetrics.exportFinished("playlist", format.name.lowercase(), ended.outcome())
        }
    }

    /** Ends the export after the song it's on, keeping the files written so far */
    fun cancel() = _state.update { if (it.stage == PlaylistExportState.Stage.Running) it.copy(isCancelled = true) else it }

    /** The user closed the export's result, so it isn't shown again */
    fun onClosed() = _state.update { if (it.stage == PlaylistExportState.Stage.Finished) PlaylistExportState() else it }

    /** How the export went, for the metrics */
    private fun PlaylistExportState.outcome(): UsageMetrics.Outcome = when {
        isCancelled -> UsageMetrics.Outcome.CANCELLED
        exportedCount == 0 && isOffline -> UsageMetrics.Outcome.OFFLINE
        exportedCount == 0 -> UsageMetrics.Outcome.ERROR
        else -> UsageMetrics.Outcome.SUCCESS
    }

    /** Exports the playlist, keeping [state] up to date */
    private suspend fun export(playlistId: Int, format: PlaylistExportFormat, destination: String) {
        val title = playlists.findPlaylist(playlistId)?.title.orEmpty()
        val entries = playlists.entriesOf(playlistId)
        _state.update { it.copy(playlistTitle = title, songCount = entries.size) }
        val names = playlists.observePlaylistTabs(playlistId).first().associate { it.tab.tabId to it.tab }

        val tabFormat = format.tabFormat
        if (tabFormat == null) exportSongList(entries, names, destination) else exportTabs(entries, names, tabFormat, title, destination)
    }

    /** Writes a line for each song to the file [destination], or deletes the file the picker made if that fails or is cancelled */
    private suspend fun exportSongList(entries: List<PlaylistEntry>, names: Map<String, Tab>, destination: String) {
        val lines = mutableListOf<String>()
        forEachSong(entries, names) { _, entry ->
            val tab = names[entry.tabId] ?: load(entry.tabId)
            lines += songLine(tab)
        }
        val ended = _state.value
        val failure = if (ended.isCancelled || lines.isEmpty()) null else try {
            documents.write(destination, (lines.joinToString("\n") + "\n").encodeToByteArray())
            return
        } catch (ex: CancellationException) {
            throw ex
        } catch (ex: Exception) {
            ex
        }
        delete(destination)
        if (failure != null) throw failure
        _state.update { it.copy(exportedCount = 0) }
    }

    /** Writes a file for each tab to a new folder in [destination], made with the first one so a failed export leaves no empty folder */
    private suspend fun exportTabs(entries: List<PlaylistEntry>, names: Map<String, Tab>, format: TabFileFormat, title: String, destination: String) {
        var folder: String? = null
        forEachSong(entries, names) { index, entry ->
            val tab = load(entry.tabId)
            val bytes = write(tab, entry.transpose, format)
            val target = folder ?: try {
                folders.createFolder(destination, TabFileNames.safeName(title, fallback = "Playlist")).also { folder = it }
            } catch (ex: Exception) {
                throw NoFolderException(ex)
            }
            val file = folders.createFile(target, TabFileNames.exportName(index + 1, entries.size, tab.songName, tab.artistName, format), format.mimeType)
            try {
                documents.write(file, bytes)
            } catch (ex: Exception) {
                delete(file)
                throw ex
            }
        }
    }

    /** Runs [export] for each entry until the user cancels, counting how it went; only a missing folder ends it early */
    private suspend fun forEachSong(entries: List<PlaylistEntry>, names: Map<String, Tab>, export: suspend (index: Int, entry: PlaylistEntry) -> Unit) {
        for ((index, entry) in entries.withIndex()) {
            if (_state.value.isCancelled) return
            try {
                export(index, entry)
                _state.update { it.copy(doneCount = it.doneCount + 1, exportedCount = it.exportedCount + 1) }
            } catch (ex: CancellationException) {
                throw ex
            } catch (ex: NoFolderException) {
                throw ex.reason
            } catch (ex: Exception) {
                val offline = ex is TabsBackend.NoInternetException
                if (offline) AppLog.i(TAG, "A tab to export isn't downloaded, and there's no internet", ex)
                else ErrorReports.unexpected(TAG, "Couldn't export a tab of a playlist", ex, "playlist.export_tab", ErrorReports.tags("tab_id" to entry.tabId))
                val name = names[entry.tabId]?.let(::songLine).orEmpty()
                _state.update { it.copy(doneCount = it.doneCount + 1, failedSongs = it.failedSongs + name, isOffline = it.isOffline || offline) }
            }
        }
    }

    /** The tab with its content, downloaded if it isn't yet; once a download failed offline, only tabs that are stored */
    private suspend fun load(tabId: String): Tab {
        // so a long playlist doesn't wait for each download to fail
        if (_state.value.isOffline && !tabs.isDownloaded(tabId)) throw TabsBackend.NoInternetException("Offline")
        return tabs.load(tabId, viewerUid = account.signedInUid.value)
    }

    /** [tab] as a file in [format], as the tab screen exports it: transposed, and with chords written and simplified as the user has them */
    private suspend fun write(tab: Tab, transpose: Int, format: TabFileFormat): ByteArray {
        val shown = settings.settings.first()
        val transposed = TabContent.transpose(tab.content, transpose, shown.useFlats)
        val content = shown.chordProfile(account.isPlus.value)?.let { TabContent.simplify(transposed, it).text } ?: transposed
        return if (format == TabFileFormat.Pdf) {
            pdfWriter.write("${tab.songName} - ${tab.artistName}", content, shown.chordNotation)
        } else {
            TabFile.write(format, content, tab.songName, tab.artistName, tab.capo).encodeToByteArray()
        }
    }

    /** Deletes a file that was made but not written, so no empty one is left behind */
    private fun delete(document: String) {
        try {
            documents.delete(document)
        } catch (ex: Exception) {
            AppLog.w(TAG, "Couldn't delete an incomplete export", ex)
        }
    }

    /** The folder for the files couldn't be made, for [reason], so no tab can be exported */
    private class NoFolderException(val reason: Exception) : Exception(reason)

    companion object {
        /** [tab]'s line in a song list */
        internal fun songLine(tab: Tab): String = listOf(tab.songName, tab.artistName).filter { it.isNotBlank() }.joinToString(" - ") { it.trim() }
    }
}
