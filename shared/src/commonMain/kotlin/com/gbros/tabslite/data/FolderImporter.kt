package com.gbros.tabslite.data

import com.gbros.tabslite.data.servertypes.SongRequestType
import com.gbros.tabslite.data.servertypes.TabRequestType
import com.gbros.tabslite.data.sync.WriteQueuedException
import com.gbros.tabslite.data.tab.FORM_CHORDS
import com.gbros.tabslite.data.tab.ImportedTab
import com.gbros.tabslite.data.tab.Tab
import com.gbros.tabslite.data.tab.TabDifficulty
import com.gbros.tabslite.data.tab.TabFile
import com.gbros.tabslite.data.tab.TabFileNames
import com.gbros.tabslite.data.tab.TabTuning
import com.gbros.tabslite.utilities.AppLog
import com.gbros.tabslite.utilities.DocumentFiles
import com.gbros.tabslite.utilities.DocumentFolders
import com.gbros.tabslite.utilities.ErrorReports
import com.gbros.tabslite.utilities.FolderItem
import com.gbros.tabslite.utilities.NotFoundException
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
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.yield

/** Where importing a folder of tab files stands */
data class FolderImportState(
    /** What it's doing */
    val stage: Stage = Stage.Idle,
    /** The folder's name, or once there's a playlist, the playlist's title */
    val name: String = "",
    /** How many tab files the folder has */
    val fileCount: Int = 0,
    /** How many of the folder's files aren't tabs: other kinds of files, and text without chords or tablature */
    val skippedCount: Int = 0,
    /** How many of [fileCount] have been read, whether or not they could be imported */
    val doneCount: Int = 0,
    /** How many tabs were added to the playlist */
    val importedCount: Int = 0,
    /** The names of the tab files that couldn't be imported */
    val failedFiles: List<String> = emptyList(),
    /** The user stopped the import, which ends after the file it's on */
    val isCancelled: Boolean = false,
    /** The import ended early because the server couldn't be reached */
    val isOffline: Boolean = false,
    /** The new playlist, or null while no tab has been added */
    val playlistId: Int? = null,
) {
    /** The steps of an import */
    enum class Stage {
        /** Nothing is being imported */
        Idle,

        /** Looking for tab files in the folder */
        Scanning,

        /** The files are counted, and the user hasn't confirmed yet */
        Ready,

        /** The folder couldn't be read */
        Unreadable,

        /** Importing the files */
        Running,

        /** Done, or ended early */
        Finished,
    }

    /** How many tab files weren't read because the import ended early */
    val notReadCount: Int get() = fileCount - doneCount
}

/**
 * Imports the tab files in a folder as the user's private tabs, into a new playlist named after the folder. They're never
 * submitted for review. It runs in the app's scope, so it carries on when the screen closes.
 */
class FolderImporter(
    /** Reads the files */
    private val documents: DocumentFiles,
    /** Lists the folder */
    private val folders: DocumentFolders,
    /** Finds the tabs' songs and saves the tabs */
    private val tabs: TabRepository,
    /** Where the playlist is made */
    private val playlists: PlaylistRepository,
    /** The account the tabs are saved in */
    private val account: AccountRepository,
    /** Runs the import on background threads */
    private val scope: CoroutineScope,
) {
    /** A tab file to import */
    private class TabFileItem(
        /** What [documents] knows it by */
        val document: String,
        /** Its file name */
        val name: String,
        /** Its size in bytes, or 0 if it isn't known */
        val size: Long,
    )

    /** The files [state] counts, in the order they're imported */
    private var files: List<TabFileItem> = emptyList()

    /** Backs [state] */
    private val _state = MutableStateFlow(FolderImportState())

    /** Where the import stands */
    val state: StateFlow<FolderImportState> = _state.asStateFlow()

    /** Looks for tab files in [folder] and its subfolders, for the user to confirm; does nothing during an import */
    fun scan(folder: String) {
        if (!enter(FolderImportState.Stage.Scanning) { it != FolderImportState.Stage.Scanning && it != FolderImportState.Stage.Running }) return
        scope.launch {
            _state.value = try {
                val name = folders.name(folder)?.trim().orEmpty().ifEmpty { UNNAMED_FOLDER }
                val found = filesIn(folder, depth = 0)
                files = found.filter { TabFileNames.isTabFile(it.name) }.map { TabFileItem(it.document, it.name, it.size) }
                FolderImportState(FolderImportState.Stage.Ready, name, fileCount = files.size, skippedCount = found.size - files.size)
            } catch (ex: CancellationException) {
                throw ex
            } catch (ex: Exception) {
                AppLog.w(TAG, "Couldn't read the folder to import", ex)
                FolderImportState(FolderImportState.Stage.Unreadable)
            }
        }
    }

    /** Moves [state] to [stage] if [from] allows its stage now, and returns whether it did */
    private fun enter(stage: FolderImportState.Stage, from: (FolderImportState.Stage) -> Boolean): Boolean {
        var entered = false
        _state.update { current ->
            entered = from(current.stage)
            if (!entered) current else if (stage == FolderImportState.Stage.Scanning) FolderImportState(stage) else current.copy(stage = stage)
        }
        return entered
    }

    /** The files in [folder], by name, and then those in each of its subfolders; hidden files and folders are left out */
    private suspend fun filesIn(folder: String, depth: Int): List<FolderItem> {
        yield()
        val items = folders.list(folder).filter { !it.name.startsWith(".") }.sortedWith(compareBy(TabFileNames.NATURAL_ORDER) { it.name })
        val subfolders = if (depth < MAX_DEPTH) items.filter { it.isFolder } else emptyList()
        return items.filter { !it.isFolder } + subfolders.flatMap { filesIn(it.document, depth + 1) }
    }

    /** Imports the files the last [scan] found, if there are any and someone is signed in */
    fun start() {
        val uid = account.signedInUid.value ?: return
        if (files.isEmpty() || !enter(FolderImportState.Stage.Running) { it == FolderImportState.Stage.Ready }) return
        scope.launch {
            try {
                Import(files, uid).run()
            } catch (ex: CancellationException) {
                throw ex
            } catch (ex: Exception) {
                ErrorReports.unexpected(TAG, "Unexpected error importing a folder", ex, "folder.import")
            }
            val ended = _state.updateAndGet { it.copy(stage = FolderImportState.Stage.Finished) }
            UsageMetrics.folderImportFinished(ended.outcome(), ended.importedCount)
        }
    }

    /** Ends the import after the file it's on, keeping what's imported so far */
    fun cancel() = _state.update { if (it.stage == FolderImportState.Stage.Running) it.copy(isCancelled = true) else it }

    /** The user closed the scan's result or the import's, so it isn't shown again; does nothing during an import */
    fun onClosed() = _state.update { if (it.stage == FolderImportState.Stage.Running || it.stage == FolderImportState.Stage.Scanning) it else FolderImportState() }

    /** How the import went, for the metrics */
    private fun FolderImportState.outcome(): UsageMetrics.Outcome = when {
        isCancelled -> UsageMetrics.Outcome.CANCELLED
        isOffline -> UsageMetrics.Outcome.OFFLINE
        importedCount == 0 -> UsageMetrics.Outcome.ERROR
        else -> UsageMetrics.Outcome.SUCCESS
    }

    /** One import of [files] into the account with [uid] */
    private inner class Import(private val files: List<TabFileItem>, private val uid: String) {
        /** The IDs of the songs found or created so far, by [songKey], so versions of a song share it */
        private val songIds = mutableMapOf<String, String>()

        /** Held while the playlist is made, as a tab that arrives late may be added at the same time as the next */
        private val playlistLock = Mutex()

        /** The new playlist, made with the first tab so an import that fails leaves no empty one */
        private var playlistId: Int? = null

        /** One file at a time, so the playlist has them in order and the server isn't flooded */
        suspend fun run() {
            for (file in files) {
                // signing out ends it too: the rest would go to no account, or to someone else's
                if (account.signedInUid.value != uid) cancel()
                if (_state.value.isCancelled) return
                try {
                    val added = import(file)
                    _state.update { if (added) it.copy(doneCount = it.doneCount + 1, importedCount = it.importedCount + 1) else it.copy(doneCount = it.doneCount + 1, skippedCount = it.skippedCount + 1) }
                } catch (ex: CancellationException) {
                    throw ex
                } catch (ex: TabsBackend.NoInternetException) {
                    AppLog.i(TAG, "A folder import ended early without internet access", ex)
                    _state.update { it.copy(isOffline = true) }
                    return
                } catch (ex: WriteQueuedException) {
                    // the tab was sent, and is added to the playlist once the server answers
                    AppLog.i(TAG, "A folder import ended early, as the server doesn't answer", ex)
                    _state.update { it.copy(doneCount = it.doneCount + 1, importedCount = it.importedCount + 1, isOffline = true) }
                    return
                } catch (ex: UnreadableFileException) {
                    AppLog.w(TAG, "A file of a folder import isn't readable as a tab: ${ex.message}")
                    fail(file)
                } catch (ex: Exception) {
                    ErrorReports.unexpected(TAG, "Couldn't import a file of a folder", ex, "folder.import_file")
                    fail(file)
                }
            }
        }

        /** Counts [file] as one that couldn't be imported */
        private fun fail(file: TabFileItem) = _state.update { it.copy(doneCount = it.doneCount + 1, failedFiles = it.failedFiles + file.name) }

        /** Saves [file]'s tab and adds it to the playlist; returns false if the file isn't a tab after all */
        private suspend fun import(file: TabFileItem): Boolean {
            if (file.size > MAX_FILE_BYTES) throw UnreadableFileException("too big")
            val text = documents.readText(file.document) ?: throw UnreadableFileException("couldn't be opened")
            // some places don't say a file's size
            if (text.length > MAX_FILE_BYTES) throw UnreadableFileException("too big")
            // a binary file with a text file's name
            if ('\u0000' in text) throw UnreadableFileException("not text")
            val song = TabFile.songOf(text)
            val imported = try {
                TabFile.read(text)
            } catch (ex: IllegalArgumentException) {
                throw UnreadableFileException("empty")
            }
            // a text file with neither chords nor tablature is a readme, say, unless it names a song (lyrics in ChordPro)
            val form = TabFile.formOf(imported.content) ?: if (song != null) FORM_CHORDS else return false
            val songId = findOrCreateSong(songsOf(song, file.name))
            tabs.createTab(newTab(songId, form, imported), isPrivate = true) { created -> playlists.addToPlaylist(playlist(), created.tabId, transpose = 0) }
            return true
        }

        /** The tab to save, with what a file doesn't say left as the app's defaults */
        private fun newTab(songId: String, form: String, imported: ImportedTab) = TabRequestType(
            song_id = songId,
            type = form,
            content = imported.content,
            difficulty = TabDifficulty.novice.name,
            tuning = TabTuning.Standard.notes,
            capo = imported.capo?.takeIf { it in CAPO_RANGE } ?: 0,
        )

        /** The playlist's ID, making the playlist if there's none yet */
        private suspend fun playlist(): Int = playlistLock.withLock {
            playlistId ?: run {
                val title = TabFileNames.unusedName(_state.value.name, taken = playlists.observePlaylists().first().map { it.title })
                val created = playlists.createPlaylist(title, description = "").playlistId
                playlistId = created
                _state.update { it.copy(name = title, playlistId = created) }
                created
            }
        }

        /** The ID of the song that's one of [candidates] (likeliest first), created as the first of them if there's none */
        private suspend fun findOrCreateSong(candidates: List<TabFile.Song>): String {
            candidates.firstNotNullOfOrNull { songIds[songKey(it)] }?.let { return it }
            val likeliest = candidates.first()
            val id = findSong(candidates) ?: createSong(likeliest)
            songIds[songKey(likeliest)] = id
            return id
        }

        /** The ID of the song in the catalog that's one of [candidates], or null */
        private suspend fun findSong(candidates: List<TabFile.Song>): String? {
            // the candidates have the same words, so one search finds them all
            val found = tabs.findSongs(candidates.first().let { listOfNotNull(it.title, it.artist).joinToString(" ") })
            return candidates.firstNotNullOfOrNull { match(it, found) }
                ?: candidates.firstNotNullOfOrNull { match(it, tabs.findSongsNamed(it.title)) }
        }

        /** The ID of the only song in [found] that [song] names, or null if there's none or it could be several */
        private fun match(song: TabFile.Song, found: List<Tab>): String? = found
            .filter { normalize(it.songName) == normalize(song.title) && (song.artist == null || normalize(it.artistName) == normalize(song.artist)) }
            .map { it.songId }.distinct().singleOrNull()

        /** Adds [song] to the catalog, where it waits for review and search doesn't show it, and returns its ID */
        private suspend fun createSong(song: TabFile.Song): String {
            val artist = (song.artist ?: UNKNOWN_ARTIST).take(MAX_NAME_LENGTH)
            val artistId = try {
                tabs.findArtistId(artist)
            } catch (ex: NotFoundException) {
                tabs.createArtist(artist)
            }
            // no genre, since the file doesn't say, which the server allows
            return tabs.createSong(SongRequestType(song_name = song.title.take(MAX_NAME_LENGTH), artist_name = artist, artist_id = artistId))
        }
    }

    /** A file that can't be read as a tab */
    private class UnreadableFileException(message: String) : Exception(message)

    companion object {
        /** How deep subfolders are looked in */
        private const val MAX_DEPTH = 5

        /** A bigger file isn't a tab, and wouldn't fit in a server document, which holds 1 MiB */
        private const val MAX_FILE_BYTES = 500_000L

        /** The longest song or artist name the server takes */
        private const val MAX_NAME_LENGTH = 300

        /** The frets the server takes a capo on */
        private val CAPO_RANGE = 0..30

        /** The artist of a new song whose file doesn't name one, since a song needs an artist */
        const val UNKNOWN_ARTIST = "Unknown Artist"

        /** The playlist's title if the folder's name can't be read */
        private const val UNNAMED_FOLDER = "Imported"

        /**
         * The songs a file may be of, likeliest first: the one it names itself ([song]), with the artist from the file's
         * name if it doesn't say, or else what [fileName] says
         */
        internal fun songsOf(song: TabFile.Song?, fileName: String): List<TabFile.Song> {
            val named = TabFileNames.songsNamedBy(fileName)
            return when {
                song == null -> named.ifEmpty { listOf(TabFile.Song(fileName, null)) }
                song.artist != null -> listOf(song)
                else -> listOf(song.copy(artist = named.firstOrNull { normalize(it.title) == normalize(song.title) }?.artist))
            }
        }

        /** [name] for comparing names that differ only in case, spaces or the kind of apostrophe */
        private fun normalize(name: String): String = name.trim().lowercase().replace('’', '\'')

        /** The same for names of the same song */
        private fun songKey(song: TabFile.Song): String = normalize(song.title) + "\n" + normalize(song.artist.orEmpty())
    }
}
