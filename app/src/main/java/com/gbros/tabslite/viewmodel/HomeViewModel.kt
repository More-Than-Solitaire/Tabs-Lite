package com.gbros.tabslite.viewmodel

import android.content.ContentResolver
import android.net.Uri
import android.util.Log
import androidx.lifecycle.LiveData
import androidx.lifecycle.MutableLiveData
import androidx.lifecycle.ViewModel
import androidx.lifecycle.asLiveData
import androidx.lifecycle.viewModelScope
import com.gbros.tabslite.ui.search.TabSearchBarViewModel
import com.gbros.tabslite.R
import com.gbros.tabslite.data.AccountRepository
import com.gbros.tabslite.data.DataAccess
import com.gbros.tabslite.data.FontStyle
import com.gbros.tabslite.data.AutoscrollMode
import com.gbros.tabslite.data.PageTurnerMode
import com.gbros.tabslite.data.PlaylistRepository
import com.gbros.tabslite.data.SettingsRepository
import com.gbros.tabslite.data.TabRepository
import com.gbros.tabslite.data.ThemeSelection
import com.gbros.tabslite.data.playlist.Playlist
import com.gbros.tabslite.data.playlist.PlaylistBackup
import com.gbros.tabslite.utilities.TAG
import com.gbros.tabslite.utilities.UsageMetrics
import com.gbros.tabslite.utilities.combine
import com.gbros.tabslite.view.homescreen.IHomeViewState
import com.gbros.tabslite.view.playlists.PlaylistsSortBy
import com.gbros.tabslite.view.usermessage.UserMessage
import dagger.assisted.Assisted
import dagger.assisted.AssistedFactory
import dagger.assisted.AssistedInject
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

@HiltViewModel(assistedFactory = HomeViewModel.HomeViewModelFactory::class)
class HomeViewModel
@AssistedInject constructor(
    @Assisted private val dataAccess: DataAccess,
    @Assisted private val tabs: TabRepository,
    @Assisted private val playlistRepository: PlaylistRepository,
    @Assisted private val account: AccountRepository,
    @Assisted private val ioDispatcher: CoroutineDispatcher = Dispatchers.IO,
) : ViewModel(), IHomeViewState {

    //#region dependency injection factory

    @AssistedFactory
    interface HomeViewModelFactory {
        fun create(dataAccess: DataAccess, tabs: TabRepository, playlistRepository: PlaylistRepository, account: AccountRepository, ioDispatcher: CoroutineDispatcher = Dispatchers.IO): HomeViewModel
    }

    //#endregion

    //#region view state

    /**
     * The percent value (0 to 100) for any ongoing import/export operation
     */
    override val playlistImportProgress: MutableLiveData<Float> = MutableLiveData(0f)

    private val _userMessage: MutableLiveData<UserMessage?> = MutableLiveData(null)

    /**
     * The result of the last import or export, to show the user
     */
    override val userMessage: LiveData<UserMessage?> = _userMessage

    private val settings = SettingsRepository(dataAccess)

    /**
     * How the playlists are currently sorted
     */
    override val playlistsSortBy: LiveData<PlaylistsSortBy> = settings.observe { it.playlistSort }.asLiveData()

    /**
     * The user's saved playlists, sorted by [playlistsSortBy]
     */
    override val playlists: LiveData<List<Playlist>> = dataAccess.getLivePlaylists().combine(playlistsSortBy) { playlists, currentSortBy ->
        when(currentSortBy) {
            PlaylistsSortBy.Name -> playlists?.sortedBy { it.title } ?: listOf()
            PlaylistsSortBy.DateAdded -> playlists?.sortedByDescending { it.dateCreated } ?: listOf()
            PlaylistsSortBy.DateModified -> playlists?.sortedByDescending { it.dateModified } ?: listOf()
            null -> playlists ?: listOf()
        }
    }

    /**
     * The sync IDs of the playlists the signed in account shares with a link
     */
    override val sharedPlaylistSyncIds: LiveData<Set<String>> =
        playlistRepository.sharedSyncIds.asLiveData()

    /**
     * The user's selected app-wide theme. Defaults to System, but can be forced to light or dark
     */
    override val selectedAppTheme: LiveData<ThemeSelection> = settings.observe { it.appTheme }.asLiveData()

    /**
     * The user's selected font style. Defaults to modern
     */
    override val selectedFontStyle: LiveData<FontStyle> = settings.observe { it.fontStyle }.asLiveData()

    /**
     * The user's selected page turner / foot pedal behavior. Defaults to autoscroll
     */
    override val selectedPageTurnerMode: LiveData<PageTurnerMode> = settings.observe { it.pageTurnerMode }.asLiveData()

    /**
     * Whether autoscroll scrolls at a set speed or follows the chords being played
     */
    override val selectedAutoscrollMode: LiveData<AutoscrollMode> = settings.observe { it.autoscrollMode }.asLiveData()

    /**
     * Whether the signed in account has Tabs Lite Pro
     */
    override val isPlus: LiveData<Boolean> = account.isPlus.asLiveData()

    //#endregion

    //#region public data

    /**
     * The view model for the TabSearchBar
     */
    val tabSearchBarViewModel = TabSearchBarViewModel(tabs = tabs, scope = viewModelScope)

    /**
     * The view model for the list of favorited songs ("Favorites" tab)
     */
    val favoriteSongListViewModel = SongListViewModel(
        playlistId = Playlist.FAVORITES_PLAYLIST_ID,
        sortBy = settings.observe { it.favoritesSort }.asLiveData(),
        saveSortBy = settings::setFavoritesSort,
        dataAccess = dataAccess,
        ioDispatcher = ioDispatcher
    )

    /**
     * The view model for the list of popular songs ("Popular" tab)
     */
    val popularSongListViewModel = SongListViewModel(
        playlistId = Playlist.TOP_TABS_PLAYLIST_ID,
        sortBy = settings.observe { it.popularSort }.asLiveData(),
        saveSortBy = settings::setPopularSort,
        dataAccess = dataAccess,
        ioDispatcher = ioDispatcher
    )

    //#endregion

    //#region public methods

    /**
     * Set the app-wide theme (light, dark, or system)
     */
    fun setAppTheme(theme: ThemeSelection) {
        CoroutineScope(ioDispatcher).launch { settings.setAppTheme(theme) }
    }

    /**
     * Set the font style (modern or mono)
     */
    fun setTextStyle(style: FontStyle) {
        CoroutineScope(ioDispatcher).launch { settings.setFontStyle(style) }
    }

    /**
     * Set what a page turner / foot pedal press does on the tab screen
     */
    fun setPageTurnerMode(mode: PageTurnerMode) {
        CoroutineScope(ioDispatcher).launch { settings.setPageTurnerMode(mode) }
    }

    /**
     * Set whether autoscroll scrolls at a set speed or follows the chords being played
     */
    fun setAutoscrollMode(mode: AutoscrollMode) {
        CoroutineScope(ioDispatcher).launch { settings.setAutoscrollMode(mode) }
        UsageMetrics.tabAutoscrollModeChanged(mode)
    }

    /**
     * handle playlist sorting
     */
    fun sortPlaylists(sortBy: PlaylistsSortBy){
        CoroutineScope(ioDispatcher).launch { settings.setPlaylistSort(sortBy) }
    }

    /**
     * Export all the user's playlists (including Favorites) to the specified file
     */
    fun exportPlaylists(destinationFile: Uri, contentResolver: ContentResolver) {
        playlistImportProgress.postValue(0.2f)

        val exportJob = CoroutineScope(ioDispatcher).async {
            val playlistsAndEntries = playlistRepository.exportBackup()
            playlistImportProgress.postValue(0.8f)

            val outputStream = contentResolver.openOutputStream(destinationFile)
                ?: throw IllegalStateException("Couldn't open $destinationFile for writing")
            outputStream.use {
                it.write(playlistsAndEntries.toByteArray())
                it.flush()
            }

            playlistImportProgress.postValue(1f)
            delay(700)
        }
        exportJob.invokeOnCompletion { ex ->
            if (ex != null) {
                _userMessage.postValue(UserMessage(R.string.message_playlist_import_export_unexpected_error, isError = true))
                Log.e(TAG, "Unexpected error during playlist export: ${ex.message}", ex)
            } else {
                _userMessage.postValue(UserMessage(R.string.message_playlist_export_success))
            }

            // reset for next export
            playlistImportProgress.postValue(0f)
        }
    }

    /**
     * Import user playlists (including Favorites) from the specified file. Also fetches each imported
     * tab from the internet.
     */
    fun importPlaylists(sourceFile: Uri, contentResolver: ContentResolver) {
        // a just-visible value to indicate that we've started the import
        playlistImportProgress.postValue(.05f)

        CoroutineScope(ioDispatcher).launch {
            val message = try {
                importPlaylistsFromFile(sourceFile, contentResolver)
            } catch (ex: Exception) {
                Log.e(TAG, "Unexpected error during playlist import: ${ex.message}", ex)
                UserMessage(R.string.message_playlist_import_export_unexpected_error, isError = true)
            }
            _userMessage.postValue(message)
            playlistImportProgress.postValue(0f)
        }
    }

    /**
     * Import the playlists in [sourceFile], returning the message that tells the user how it went
     */
    private suspend fun importPlaylistsFromFile(sourceFile: Uri, contentResolver: ContentResolver): UserMessage {
        val fileContent = try {
            contentResolver.openInputStream(sourceFile)?.use { it.reader().readText() }
        } catch (ex: Exception) {
            Log.w(TAG, "Couldn't read the playlist import file: ${ex.message}", ex)
            null
        }

        val backup = PlaylistBackup.read(fileContent)
        if (backup !is PlaylistBackup.ReadResult.Success || !backup.hasContent) {
            Log.w(TAG, "Nothing to import from the playlist import file: $backup")
            return nothingImportedMessage(backup)
        }

        val result = playlistRepository.importBackup(backup.playlists) { progress -> playlistImportProgress.postValue(progress) }

        // pause at 100% progress for a moment before setting progress to 0
        playlistImportProgress.postValue(1f)
        delay(700)

        return result.toUserMessage()
    }

    /**
     * Called once the UI has shown [userMessage], so it isn't shown again
     */
    fun onUserMessageShown() {
        _userMessage.value = null
    }

    /**
     * Create a new playlist and add it to the local database
     */
    fun createPlaylist(title: String, description: String) {
        CoroutineScope(ioDispatcher).launch {
            playlistRepository.createPlaylist(title, description)
        }
    }

    //#endregion

}