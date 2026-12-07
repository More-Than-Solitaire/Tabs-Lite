package com.gbros.tabslite.ui.home

import android.content.ContentResolver
import android.net.Uri
import android.util.Log
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.gbros.tabslite.R
import com.gbros.tabslite.data.AccountRepository
import com.gbros.tabslite.data.AutoscrollMode
import com.gbros.tabslite.data.FontStyle
import com.gbros.tabslite.data.PageTurnerMode
import com.gbros.tabslite.data.PlaylistRepository
import com.gbros.tabslite.data.Settings
import com.gbros.tabslite.data.SettingsRepository
import com.gbros.tabslite.data.TabRepository
import com.gbros.tabslite.data.ThemeSelection
import com.gbros.tabslite.data.playlist.Playlist
import com.gbros.tabslite.data.playlist.PlaylistBackup
import com.gbros.tabslite.data.playlist.PlaylistTab
import com.gbros.tabslite.ui.search.TabSearchBarViewModel
import com.gbros.tabslite.utilities.TAG
import com.gbros.tabslite.utilities.UsageMetrics
import com.gbros.tabslite.view.playlists.PlaylistsSortBy
import com.gbros.tabslite.view.songlist.SortBy
import com.gbros.tabslite.view.usermessage.UserMessage
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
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
)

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
     * The sync IDs of the playlists the signed in account shares with a link
     */
    val sharedPlaylistSyncIds: Set<String> = emptySet(),

    val appTheme: ThemeSelection = Settings().appTheme,
    val fontStyle: FontStyle = Settings().fontStyle,
    val pageTurnerMode: PageTurnerMode = Settings().pageTurnerMode,

    /**
     * Whether autoscroll scrolls at a set speed or follows the chords being played
     */
    val autoscrollMode: AutoscrollMode = Settings().autoscrollMode,

    /**
     * Whether the signed in account has Tabs Lite Pro, which page turner / foot pedal support needs
     */
    val isPlus: Boolean = false,

    /**
     * Progress of an import or export, from 0 to 1 (0 when there's none)
     */
    val importProgress: Float = 0f,

    /**
     * The result of the last import or export, to show the user (cleared once shown)
     */
    val userMessage: UserMessage? = null,
)

/**
 * The home screen: Favorites, Popular, the user's playlists, and the settings menu
 */
class HomeViewModel(
    tabs: TabRepository,
    private val playlists: PlaylistRepository,
    account: AccountRepository,
    private val settings: SettingsRepository,
    /**
     * Where backup files are read and written, which blocks
     */
    private val ioDispatcher: CoroutineDispatcher = Dispatchers.IO,
) : ViewModel() {

    private data class Progress(val importProgress: Float = 0f, val userMessage: UserMessage? = null)

    private val progress = MutableStateFlow(Progress())

    private val songLists = combine(
        playlists.observePlaylistTabs(Playlist.FAVORITES_PLAYLIST_ID),
        playlists.observePlaylistTabs(Playlist.TOP_TABS_PLAYLIST_ID),
        playlists.observePlaylists(),
        settings.settings,
    ) { favorites, popular, playlistList, settings ->
        HomeUiState(
            favorites = SongListUiState(sortSongs(favorites, settings.favoritesSort), settings.favoritesSort),
            popular = SongListUiState(sortSongs(popular, settings.popularSort), settings.popularSort),
            playlists = sortPlaylists(playlistList, settings.playlistSort),
            playlistsSortBy = settings.playlistSort,
            appTheme = settings.appTheme,
            fontStyle = settings.fontStyle,
            pageTurnerMode = settings.pageTurnerMode,
            autoscrollMode = settings.autoscrollMode,
        )
    }

    val state: StateFlow<HomeUiState> = combine(songLists, playlists.sharedSyncIds, account.isPlus, progress) { state, shared, isPlus, progress ->
        state.copy(sharedPlaylistSyncIds = shared, isPlus = isPlus, importProgress = progress.importProgress, userMessage = progress.userMessage)
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), HomeUiState())

    val tabSearchBarViewModel = TabSearchBarViewModel(tabs = tabs, scope = viewModelScope)

    //#region settings

    fun setAppTheme(theme: ThemeSelection) {
        viewModelScope.launch { settings.setAppTheme(theme) }
    }

    fun setTextStyle(style: FontStyle) {
        viewModelScope.launch { settings.setFontStyle(style) }
    }

    /**
     * Set what a page turner / foot pedal press does on the tab screen
     */
    fun setPageTurnerMode(mode: PageTurnerMode) {
        viewModelScope.launch { settings.setPageTurnerMode(mode) }
    }

    /**
     * Set whether autoscroll scrolls at a set speed or follows the chords being played
     */
    fun setAutoscrollMode(mode: AutoscrollMode) {
        viewModelScope.launch { settings.setAutoscrollMode(mode) }
        UsageMetrics.tabAutoscrollModeChanged(mode)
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

    //#endregion

    //#region playlists and backups

    fun createPlaylist(title: String, description: String) {
        playlists.edit { createPlaylist(title, description) }
    }

    /**
     * Export all the user's playlists (including Favorites) to the specified file
     */
    fun exportPlaylists(destinationFile: Uri, contentResolver: ContentResolver) {
        progress.update { it.copy(importProgress = 0.2f) }
        viewModelScope.launch {
            val message = try {
                val backup = playlists.exportBackup()
                progress.update { it.copy(importProgress = 0.8f) }
                withContext(ioDispatcher) {
                    val outputStream = contentResolver.openOutputStream(destinationFile)
                        ?: throw IllegalStateException("Couldn't open $destinationFile for writing")
                    outputStream.use {
                        it.write(backup.toByteArray())
                        it.flush()
                    }
                }
                progress.update { it.copy(importProgress = 1f) }
                delay(700)
                UserMessage(R.string.message_playlist_export_success)
            } catch (ex: CancellationException) {
                throw ex
            } catch (ex: Exception) {
                Log.e(TAG, "Unexpected error during playlist export: ${ex.message}", ex)
                UserMessage(R.string.message_playlist_import_export_unexpected_error, isError = true)
            }
            progress.value = Progress(userMessage = message)
        }
    }

    /**
     * Import user playlists (including Favorites) from the specified file. Also fetches each imported
     * tab from the internet.
     */
    fun importPlaylists(sourceFile: Uri, contentResolver: ContentResolver) {
        // a just-visible value to show the import has started
        progress.update { it.copy(importProgress = 0.05f) }
        viewModelScope.launch {
            val message = try {
                importPlaylistsFromFile(sourceFile, contentResolver)
            } catch (ex: CancellationException) {
                throw ex
            } catch (ex: Exception) {
                Log.e(TAG, "Unexpected error during playlist import: ${ex.message}", ex)
                UserMessage(R.string.message_playlist_import_export_unexpected_error, isError = true)
            }
            progress.value = Progress(userMessage = message)
        }
    }

    /**
     * Import the playlists in [sourceFile], returning the message that tells the user how it went
     */
    private suspend fun importPlaylistsFromFile(sourceFile: Uri, contentResolver: ContentResolver): UserMessage {
        val fileContent = try {
            withContext(ioDispatcher) { contentResolver.openInputStream(sourceFile)?.use { it.reader().readText() } }
        } catch (ex: CancellationException) {
            throw ex
        } catch (ex: Exception) {
            Log.w(TAG, "Couldn't read the playlist import file: ${ex.message}", ex)
            null
        }

        val backup = PlaylistBackup.read(fileContent)
        if (backup !is PlaylistBackup.ReadResult.Success || !backup.hasContent) {
            Log.w(TAG, "Nothing to import from the playlist import file: $backup")
            return nothingImportedMessage(backup)
        }

        val result = playlists.importBackup(backup.playlists) { importProgress -> progress.update { it.copy(importProgress = importProgress) } }

        // pause at 100% for a moment before the progress goes away
        progress.update { it.copy(importProgress = 1f) }
        delay(700)

        return result.toUserMessage()
    }

    /**
     * Called once the screen has shown the user message, so it isn't shown again
     */
    fun onUserMessageShown() {
        progress.update { it.copy(userMessage = null) }
    }

    //#endregion

    companion object {
        fun sortSongs(songs: List<PlaylistTab>, sortBy: SortBy): List<PlaylistTab> = when (sortBy) {
            SortBy.Name -> songs.sortedBy { it.tab.songName }
            SortBy.Popularity -> songs.sortedByDescending { it.tab.votes }
            SortBy.ArtistName -> songs.sortedBy { it.tab.artistName }
            SortBy.DateAdded -> songs.sortedByDescending { it.entry.dateAdded }
        }

        fun sortPlaylists(playlists: List<Playlist>, sortBy: PlaylistsSortBy): List<Playlist> = when (sortBy) {
            PlaylistsSortBy.Name -> playlists.sortedBy { it.title }
            PlaylistsSortBy.DateAdded -> playlists.sortedByDescending { it.dateCreated }
            PlaylistsSortBy.DateModified -> playlists.sortedByDescending { it.dateModified }
        }
    }
}
