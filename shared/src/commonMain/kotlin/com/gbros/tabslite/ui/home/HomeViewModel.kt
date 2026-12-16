package com.gbros.tabslite.ui.home

import com.gbros.tabslite.ui.common.CreateOnWeb
import com.gbros.tabslite.ui.common.createUserPlaylist
import com.gbros.tabslite.utilities.Screenshot
import com.gbros.tabslite.utilities.AppLog
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.gbros.tabslite.data.NowPlayingRepository
import com.gbros.tabslite.ui.common.Message
import com.gbros.tabslite.data.AccountRepository
import com.gbros.tabslite.data.AutoscrollMode
import com.gbros.tabslite.data.FontStyle
import com.gbros.tabslite.data.PlaylistRepository
import com.gbros.tabslite.data.PlaylistRepository.ImportStatus
import com.gbros.tabslite.data.Settings
import com.gbros.tabslite.data.SettingsRepository
import com.gbros.tabslite.data.TabRepository
import com.gbros.tabslite.data.ThemeSelection
import com.gbros.tabslite.data.playlist.Playlist
import com.gbros.tabslite.data.playlist.PlaylistBackup
import com.gbros.tabslite.data.playlist.PlaylistTab
import com.gbros.tabslite.ui.search.TabSearchBarViewModel
import com.gbros.tabslite.utilities.ErrorReports
import com.gbros.tabslite.utilities.DocumentFiles
import com.gbros.tabslite.utilities.FeedbackSender
import com.gbros.tabslite.utilities.UserFeedback
import com.gbros.tabslite.utilities.TAG
import com.gbros.tabslite.ui.common.PlaylistsSortBy
import com.gbros.tabslite.ui.common.SongSelection
import com.gbros.tabslite.ui.common.SongSelectionUiState
import com.gbros.tabslite.ui.common.SortBy
import com.gbros.tabslite.ui.common.UserMessage
import com.gbros.tabslite.utilities.UsageMetrics
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.IO
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * One of the song lists on the home screen (Favorites or Popular)
 */
data class SongListUiState(
    /**
     * The songs, sorted by [sortBy]
     */
    val songs: List<PlaylistTab> = emptyList(),
    val sortBy: SortBy = SortBy.DateAdded,

    /**
     * Whether the list hasn't been read yet, so the screen shows nothing rather than an empty list
     */
    val isLoading: Boolean = false,
) {
    /**
     * Whether the list has been read and has no songs
     */
    val isEmpty: Boolean get() = !isLoading && songs.isEmpty()
}

/**
 * What the home screen shows
 */
data class HomeUiState(
    val favorites: SongListUiState = SongListUiState(sortBy = Settings().favoritesSort),
    val popular: SongListUiState = SongListUiState(sortBy = Settings().popularSort),

    /**
     * The user's playlists, sorted by [playlistsSortBy]
     */
    val playlists: List<Playlist> = emptyList(),
    val playlistsSortBy: PlaylistsSortBy = Settings().playlistSort,

    /**
     * What the user is searching their playlists for; [playlists] only has the ones that match it
     */
    val playlistQuery: String = "",

    /**
     * How many playlists the user has, whatever [playlistQuery] is
     */
    val playlistCount: Int = 0,

    /**
     * The sync IDs of the playlists the signed in account shares with a link
     */
    val sharedPlaylistSyncIds: Set<String> = emptySet(),

    /**
     * The sync IDs of the playlists the signed in account shares with people
     */
    val playlistsSharedWithPeople: Set<String> = emptySet(),

    val appTheme: ThemeSelection = Settings().appTheme,
    val fontStyle: FontStyle = Settings().fontStyle,

    /**
     * Whether autoscroll scrolls at a set speed or follows the chords being played
     */
    val autoscrollMode: AutoscrollMode = Settings().autoscrollMode,

    /**
     * Whether Import tab first says which files it reads, before opening the file picker; false once
     * the user asked not to be told again
     */
    val showImportTabFormats: Boolean = !Settings().importTabFormatsDismissed,

    /**
     * Whether the signed in account has Tabs Lite Pro, which page turner / foot pedal support needs
     */
    val isPlus: Boolean = false,

    /**
     * The signed in account's email address, which the feedback form starts with, or null
     */
    val accountEmail: String? = null,

    /**
     * Whether this edition has accounts. Without them the menu hides the account entry (Pro),
     * importing a tab (which needs sign-in to submit), and creating a tab opens
     * [com.gbros.tabslite.ui.common.CreateOnWeb.CREATE] instead of the create screen; feedback is an
     * email instead of a report.
     */
    val accountsAvailable: Boolean = true,

    /**
     * Progress of an import or export, from 0 to 1 (0 when there's none)
     */
    val importProgress: Float = 0f,

    /**
     * The result of the last import or export, to show the user (cleared once shown)
     */
    val userMessage: UserMessage? = null,

    /**
     * The songs picked from Favorites or Popular to add to a playlist
     */
    val selection: SongSelectionUiState = SongSelectionUiState(),

    /**
     * Whether the device storage was full when the app started, so it runs on an in-memory copy of
     * the saved playlists and nothing the user changes is saved
     */
    val storageFull: Boolean = false,
) {
    /**
     * Whether the menu has the account entry (Tabs Lite Pro); there are no accounts in an edition without them
     */
    val showAccount: Boolean get() = accountsAvailable

    /**
     * Whether the menu offers importing a tab file, which needs sign-in to submit
     */
    val showImportTab: Boolean get() = accountsAvailable

    /**
     * Where Create tab goes without accounts (the website), or null for the app's own create screen
     */
    val createTabOnWebUrl: String? get() = if (accountsAvailable) null else CreateOnWeb.CREATE

    /**
     * Whether Send feedback is an email to support (without accounts) rather than the feedback form
     */
    val sendsFeedbackByEmail: Boolean get() = !accountsAvailable

    /**
     * Whether the menu links to the app's Google Play page to leave a review. The edition without
     * accounts is the free software one (F-Droid, GitHub Releases), which isn't on Google Play.
     */
    val showLeaveReview: Boolean get() = accountsAvailable
}

/**
 * The device storage, as the home screen's storage full banner needs it
 */
interface StorageStatus {
    /**
     * Whether the app is running on an in-memory copy of the saved data because storage was full
     */
    val startedFull: Boolean

    /**
     * Whether storage is still too full to open the saved database
     */
    fun isFull(): Boolean

    /**
     * Restart the app, so it opens the saved database
     */
    fun restartApp()

    /**
     * Storage that was never full
     */
    object Available : StorageStatus {
        override val startedFull = false
        override fun isFull() = false
        override fun restartApp() {}
    }
}

/**
 * The home screen: Favorites, Popular, the user's playlists, and the settings menu
 */
class HomeViewModel(
    tabs: TabRepository,
    private val playlists: PlaylistRepository,
    private val account: AccountRepository,
    private val settings: SettingsRepository,
    nowPlaying: NowPlayingRepository,
    /**
     * Where backup files are read and written, which blocks
     */
    private val ioDispatcher: CoroutineDispatcher = Dispatchers.IO,
    private val storage: StorageStatus = StorageStatus.Available,
    private val feedback: FeedbackSender,
    /**
     * The backup files the user picks to import from or export to
     */
    private val documents: DocumentFiles,
) : ViewModel() {

    private data class Progress(val importProgress: Float = 0f, val userMessage: UserMessage? = null)

    private val progress = MutableStateFlow(Progress())

    private val selection = SongSelection(playlists, viewModelScope)

    private val playlistQuery = MutableStateFlow("")

    init {
        // Popular's entries are all replaced each time it refreshes, so songs picked from it stay
        // picked by their tab
        selection.follow(playlists.observePlaylistTabs(Playlist.TOP_TABS_PLAYLIST_ID))
    }

    private val songLists = combine(
        playlists.observePlaylistTabs(Playlist.FAVORITES_PLAYLIST_ID),
        playlists.observePlaylistTabs(Playlist.TOP_TABS_PLAYLIST_ID),
        playlists.observePlaylists(),
        settings.settings,
        selection.state,
    ) { favorites, popular, playlistList, settings, selection ->
        HomeUiState(
            favorites = SongListUiState(sortSongs(favorites, settings.favoritesSort), settings.favoritesSort),
            popular = SongListUiState(sortSongs(popular, settings.popularSort), settings.popularSort),
            playlists = sortPlaylists(playlistList, settings.playlistSort),
            playlistsSortBy = settings.playlistSort,
            appTheme = settings.appTheme,
            fontStyle = settings.fontStyle,
            autoscrollMode = settings.autoscrollMode,
            showImportTabFormats = !settings.importTabFormatsDismissed,
            selection = selection,
        )
    }

    /**
     * The import, which runs in the app's scope, so it carries on (and is shown here) after the
     * screen that started it is gone. Each outcome's message is made once, since the screen shows
     * every new message.
     */
    private val runningImport = playlists.importStatus.map { status ->
        when (status) {
            is ImportStatus.Running -> Progress(importProgress = status.progress.coerceAtLeast(JUST_VISIBLE_PROGRESS))
            is ImportStatus.Finished -> Progress(userMessage = status.result.toUserMessage())
            ImportStatus.Failed -> Progress(userMessage = UserMessage(Message.PlaylistImportExportUnexpectedError, isError = true))
            ImportStatus.Idle -> Progress()
        }
    }

    val state: StateFlow<HomeUiState> = combine(
        songLists,
        combine(playlists.sharedSyncIds, playlists.sharedWithPeopleSyncIds) { link, people -> link to people },
        combine(account.isPlus, account.currentUser) { isPlus, user -> isPlus to user?.email },
        progress,
        combine(runningImport, playlistQuery) { import, query -> import to query },
    ) { state, (shared, withPeople), (isPlus, email), progress, (import, query) ->
        state.copy(
            playlists = filterPlaylists(state.playlists, query),
            playlistQuery = query,
            playlistCount = state.playlists.size,
            sharedPlaylistSyncIds = shared,
            playlistsSharedWithPeople = withPeople,
            isPlus = isPlus,
            accountEmail = email,
            importProgress = if (import.importProgress > 0f) import.importProgress else progress.importProgress,
            // onUserMessageShown clears them in the same order
            userMessage = progress.userMessage ?: import.userMessage,
            storageFull = storage.startedFull,
            accountsAvailable = account.accountsAvailable,
        )
    }.stateIn(
        viewModelScope,
        SharingStarted.WhileSubscribed(5_000),
        HomeUiState(
            favorites = SongListUiState(sortBy = Settings().favoritesSort, isLoading = true),
            popular = SongListUiState(sortBy = Settings().popularSort, isLoading = true),
            storageFull = storage.startedFull,
            accountsAvailable = account.accountsAvailable,
        ),
    )

    val tabSearchBarViewModel = TabSearchBarViewModel(tabs = tabs, nowPlaying = nowPlaying, scope = viewModelScope)

    /**
     * Try again on the storage full banner: restart on the saved database if storage has been
     * freed, or say it's still full
     */
    fun onStorageFullTryAgain() {
        if (storage.isFull()) {
            progress.update { it.copy(userMessage = UserMessage(Message.StorageStillFull, isError = true)) }
        } else {
            storage.restartApp()
        }
    }

    //#region settings

    fun setAppTheme(theme: ThemeSelection) {
        viewModelScope.launch { settings.setAppTheme(theme) }
    }

    fun setTextStyle(style: FontStyle) {
        viewModelScope.launch { settings.setFontStyle(style) }
    }

    /**
     * Set whether autoscroll scrolls at a set speed or follows the chords being played
     */
    fun setAutoscrollMode(mode: AutoscrollMode) {
        viewModelScope.launch { settings.setAutoscrollMode(mode) }
        UsageMetrics.tabAutoscrollModeChanged(mode)
    }

    /**
     * Import tab opens the file picker straight away from now on, without saying which files it reads
     */
    fun dismissImportTabFormats() {
        viewModelScope.launch { settings.setImportTabFormatsDismissed(true) }
    }

    fun sortFavorites(sortBy: SortBy) {
        viewModelScope.launch { settings.setFavoritesSort(sortBy) }
    }

    fun sortPopular(sortBy: SortBy) {
        viewModelScope.launch { settings.setPopularSort(sortBy) }
    }

    fun sortPlaylists(sortBy: PlaylistsSortBy) {
        viewModelScope.launch { settings.setPlaylistSort(sortBy) }
    }

    /**
     * Search the user's playlists: [HomeUiState.playlists] then only has the ones whose title or
     * description has every word of [query]
     */
    fun searchPlaylists(query: String) {
        playlistQuery.value = query
    }

    //#endregion

    //#region playlists and backups

    fun createPlaylist(title: String, description: String) {
        val tag = TAG
        playlists.edit { createUserPlaylist(title, description, from = "home", logTag = tag) }
    }

    /**
     * The last home page reported, so returning to the screen or rotating it doesn't count again
     */
    private var viewedPage: Int? = null

    /**
     * The user settled on a page of the home screen (0 Favorites, 1 Popular, 2 Playlists)
     */
    fun onPageViewed(page: Int) {
        if (page == viewedPage) return
        viewedPage = page
        val name = when (page) {
            0 -> "favorites"
            1 -> "popular"
            2 -> "playlists"
            else -> return
        }
        UsageMetrics.homePageViewed(name)
    }

    /**
     * Pick or unpick a song in Favorites or Popular
     */
    fun toggleSongSelected(entryId: Int) = selection.toggle(entryId)

    fun clearSongSelection() = selection.clear()

    fun chooseSelectionTargetPlaylist(playlist: Playlist) = selection.chooseTarget(playlist)

    fun createSelectionTargetPlaylist(title: String, description: String) = selection.createTarget(title, description)

    /**
     * Add the picked songs to the playlist chosen for them, in the order they're shown (Favorites
     * first, if songs are picked from both lists)
     */
    fun addSelectedSongsToPlaylist() {
        val state = state.value
        val target = state.selection.targetPlaylist ?: return
        selection.addTo(target, state.favorites.songs + state.popular.songs) {
            progress.update { it.copy(userMessage = UserMessage(Message.SongsAddedToPlaylist, listOf(target.title))) }
        }
    }

    /**
     * Export all the user's playlists (including Favorites) to the specified file (a document the
     * platform's file picker returned, see [DocumentFiles])
     */
    fun exportPlaylists(destinationFile: String) {
        // An export is too quick to measure, so the bar only shows its steps: started, read, written.
        progress.update { it.copy(importProgress = 0.2f) }
        viewModelScope.launch {
            val message = try {
                val backup = playlists.exportBackup()
                progress.update { it.copy(importProgress = 0.8f) }
                withContext(ioDispatcher) { documents.write(destinationFile, backup.encodeToByteArray()) }
                progress.update { it.copy(importProgress = 1f) }
                delay(EXPORT_FINISHED_SHOWN_MS)
                UsageMetrics.exportFinished("playlists", "json", UsageMetrics.Outcome.SUCCESS)
                UserMessage(Message.PlaylistExportSuccess, file = UserMessage.SavedFile(destinationFile, UserMessage.SavedFile.TEXT))
            } catch (ex: CancellationException) {
                throw ex
            } catch (ex: Exception) {
                ErrorReports.unexpected(TAG, "Unexpected error during playlist export: ${ex.message}", ex, "playlist.export")
                UsageMetrics.exportFinished("playlists", "json", UsageMetrics.Outcome.ERROR)
                UserMessage(Message.PlaylistImportExportUnexpectedError, isError = true)
            }
            progress.value = Progress(userMessage = message)
        }
    }

    /**
     * Import user playlists (including Favorites) from the specified file, and download each
     * imported tab. The import itself runs in the app's scope (see [PlaylistRepository.startImport]),
     * so it carries on if this screen closes or the screen turns off.
     */
    fun importPlaylists(sourceFile: String) {
        progress.update { it.copy(importProgress = JUST_VISIBLE_PROGRESS) }
        viewModelScope.launch {
            val message = try {
                startImportFromFile(sourceFile)
            } catch (ex: CancellationException) {
                throw ex
            } catch (ex: Exception) {
                ErrorReports.unexpected(TAG, "Unexpected error during playlist import: ${ex.message}", ex, "playlist.import")
                UserMessage(Message.PlaylistImportExportUnexpectedError, isError = true)
            }
            // from here, the import's progress and outcome come from the repository
            progress.value = Progress(userMessage = message)
        }
    }

    /**
     * Read [sourceFile] and start importing its playlists
     *
     * @return The message telling the user why nothing was imported, or null if the import started
     */
    private suspend fun startImportFromFile(sourceFile: String): UserMessage? {
        val fileContent = try {
            withContext(ioDispatcher) { documents.readText(sourceFile) }
        } catch (ex: CancellationException) {
            throw ex
        } catch (ex: Exception) {
            AppLog.w(TAG, "Couldn't read the playlist import file: ${ex.message}", ex)
            null
        }

        val backup = PlaylistBackup.read(fileContent)
        if (backup !is PlaylistBackup.ReadResult.Success || !backup.hasContent) {
            AppLog.w(TAG, "Nothing to import from the playlist import file: $backup")
            return nothingImportedMessage(backup)
        }

        playlists.startImport(backup.playlists)
        return null
    }

    /**
     * Send the feedback the user wrote in the main menu's Send feedback form, with [screenshot] of
     * the home screen if they kept it
     */
    fun sendFeedback(message: String, email: String?, screenshot: Screenshot?) {
        if (message.isBlank()) return
        val tags = UserFeedback.tags(signedIn = account.signedInUid.value != null, pro = account.isPlus.value)
        viewModelScope.launch {
            val sent = withContext(ioDispatcher) { feedback.send(UserFeedback(message, email, tags), screenshot) }
            progress.update { it.copy(userMessage = UserMessage(if (sent) Message.FeedbackSent else Message.FeedbackFailed)) }
        }
    }

    /**
     * Called once the screen has shown the user message, so it isn't shown again
     */
    fun onUserMessageShown() {
        // this screen's own message is shown before the import's (see [state]), so it's the one that was shown
        if (progress.value.userMessage != null) {
            progress.update { it.copy(userMessage = null) }
        } else {
            playlists.onImportOutcomeShown()
        }
    }

    //#endregion

    companion object {
        /**
         * Progress that shows an import or export has started
         */
        private const val JUST_VISIBLE_PROGRESS = 0.05f

        /**
         * How long the full progress bar stays after an export, so it's seen to finish
         */
        private const val EXPORT_FINISHED_SHOWN_MS = 700L

        fun sortSongs(songs: List<PlaylistTab>, sortBy: SortBy): List<PlaylistTab> = when (sortBy) {
            SortBy.Name -> songs.sortedBy { it.tab.songName }
            SortBy.Popularity -> songs.sortedByDescending { it.tab.votes }
            SortBy.ArtistName -> songs.sortedBy { it.tab.artistName }
            SortBy.DateAdded -> songs.sortedByDescending { it.entry.dateAdded }
        }

        /**
         * The playlists whose title or description has every word of [query] (ignoring case); all of
         * them if the query is blank
         */
        fun filterPlaylists(playlists: List<Playlist>, query: String): List<Playlist> {
            val words = query.split(' ', '\t', '\n').filter { it.isNotEmpty() }
            if (words.isEmpty()) return playlists
            return playlists.filter { playlist ->
                words.all { word ->
                    playlist.title.contains(word, ignoreCase = true) || playlist.description.contains(word, ignoreCase = true)
                }
            }
        }

        fun sortPlaylists(playlists: List<Playlist>, sortBy: PlaylistsSortBy): List<Playlist> = when (sortBy) {
            PlaylistsSortBy.Name -> playlists.sortedBy { it.title }
            PlaylistsSortBy.DateAdded -> playlists.sortedByDescending { it.dateCreated }
            PlaylistsSortBy.DateModified -> playlists.sortedByDescending { it.dateModified }
        }
    }
}
