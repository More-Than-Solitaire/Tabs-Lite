package com.gbros.tabslite.testing

import androidx.lifecycle.LiveData
import androidx.lifecycle.Observer
import com.gbros.tabslite.data.AutoscrollMode
import com.gbros.tabslite.data.ThemeSelection
import com.gbros.tabslite.data.chord.Instrument
import com.gbros.tabslite.data.playlist.Playlist
import com.gbros.tabslite.data.tab.TabType
import androidx.compose.ui.text.input.TextFieldValue
import com.gbros.tabslite.data.tab.SongGenre
import com.gbros.tabslite.ui.create.CreateSongUiState
import com.gbros.tabslite.ui.create.CreateSongViewModel
import com.gbros.tabslite.ui.create.CreateTabActions
import com.gbros.tabslite.ui.create.CreateTabUiState
import com.gbros.tabslite.ui.create.CreateTabViewModel
import com.gbros.tabslite.ui.account.AccountUiState
import com.gbros.tabslite.ui.account.AccountViewModel
import com.gbros.tabslite.ui.playlist.PlaylistUiState
import com.gbros.tabslite.ui.playlist.PlaylistViewModel
import com.gbros.tabslite.ui.search.SearchSuggestionsUiState
import com.gbros.tabslite.ui.search.SearchUiState
import com.gbros.tabslite.ui.search.SearchViewModel
import com.gbros.tabslite.ui.search.SongVersionUiState
import com.gbros.tabslite.ui.search.SongVersionViewModel
import com.gbros.tabslite.ui.search.TabSearchBarViewModel
import com.gbros.tabslite.ui.settings.AdvancedSettingsUiState
import com.gbros.tabslite.ui.settings.AdvancedSettingsViewModel
import com.gbros.tabslite.view.homescreen.IHomeViewState
import com.gbros.tabslite.view.songlist.ISongListViewState
import com.gbros.tabslite.view.songlist.SortBy
import com.gbros.tabslite.view.tabview.ITabViewState
import com.gbros.tabslite.viewmodel.HomeViewModel
import com.gbros.tabslite.viewmodel.TabViewModel
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch

/**
 * A screen the test has opened. While open, it observes all of its view state, like the composable
 * does while it's visible (some state is only computed while observed, and some actions read it).
 */
abstract class OpenScreen {
    /**
     * The view state objects whose `LiveData` this screen shows, with the interface that defines it
     */
    protected open val viewStates: List<Pair<Any, Class<*>>> = emptyList()

    /**
     * The state this screen collects, for screens whose view model exposes a `StateFlow`
     */
    protected open val stateFlows: List<StateFlow<*>> = emptyList()

    private val collectors = mutableListOf<Job>()

    private val observed = mutableListOf<LiveData<*>>()
    private val observer = Observer<Any?> { }

    internal fun startObserving(scope: CoroutineScope) {
        stateFlows.forEach { flow -> collectors.add(scope.launch { flow.collect { } }) }
        for ((viewState, viewStateInterface) in viewStates) {
            viewStateInterface.methods
                .filter { it.parameterCount == 0 && LiveData::class.java.isAssignableFrom(it.returnType) }
                .forEach { getter ->
                    @Suppress("UNCHECKED_CAST")
                    val liveData = getter.invoke(viewState) as LiveData<Any?>
                    liveData.observeForever(observer)
                    observed.add(liveData)
                }
        }
    }

    internal fun stopObserving() {
        collectors.forEach { it.cancel() }
        collectors.clear()
        @Suppress("UNCHECKED_CAST")
        observed.forEach { (it as LiveData<Any?>).removeObserver(observer) }
        observed.clear()
    }
}

/**
 * The home screen. Its view state is [IHomeViewState]; the Favorites and Popular lists are
 * [favorites] and [popular].
 */
class TestHomeScreen internal constructor(
    private val viewModel: HomeViewModel,
) : OpenScreen(), IHomeViewState by viewModel {

    /**
     * The Favorites list
     */
    val favorites: ISongListViewState = viewModel.favoriteSongListViewModel

    /**
     * The Popular list
     */
    val popular: ISongListViewState = viewModel.popularSongListViewModel

    override val viewStates: List<Pair<Any, Class<*>>> = listOf(
        viewModel to IHomeViewState::class.java,
        favorites to ISongListViewState::class.java,
        popular to ISongListViewState::class.java,
    )

    /**
     * Pick the app theme in the settings menu
     */
    fun chooseTheme(theme: ThemeSelection) = viewModel.setAppTheme(theme)

    /**
     * Pick how autoscroll moves in the settings menu
     */
    fun chooseAutoscrollMode(mode: AutoscrollMode) = viewModel.setAutoscrollMode(mode)

    /**
     * Change how the Favorites list is sorted
     */
    fun sortFavorites(sortBy: SortBy) = viewModel.favoriteSongListViewModel.onSortSelectionChange(sortBy)

    /**
     * Create a new, empty playlist from the Playlists tab
     */
    fun createPlaylist(title: String, description: String = "") = viewModel.createPlaylist(title, description)
}

/**
 * A playlist
 */
class TestPlaylistScreen internal constructor(
    private val viewModel: PlaylistViewModel,
) : OpenScreen() {

    /**
     * What the screen shows
     */
    val state: StateFlow<PlaylistUiState> = viewModel.state

    override val stateFlows: List<StateFlow<*>> = listOf(state)

    /**
     * Drag the song at [fromIndex] to [toIndex]
     */
    fun drag(fromIndex: Int, toIndex: Int) = viewModel.reorderPlaylistEntry(fromIndex, toIndex)

    /**
     * Remove the song at [index] from the playlist
     */
    fun remove(index: Int) = viewModel.entryRemoved(state.value.songs[index].entry)

    /**
     * Edit the playlist's title (saved when the title field loses focus)
     */
    fun rename(title: String) = viewModel.titleChanged(title)

    /**
     * Delete the playlist with the trash button, confirming the dialog
     */
    fun delete() = viewModel.playlistDeleted()
}

/**
 * The search bar at the top of a screen
 */
class TestSearchBar internal constructor(private val searchBar: TabSearchBarViewModel) {
    /**
     * What's typed in the search bar
     */
    val query: String get() = searchBar.query

    /**
     * The songs and searches it suggests for [query]
     */
    val suggestions: StateFlow<SearchSuggestionsUiState> = searchBar.suggestions

    /**
     * Type [text] into the search bar, replacing what's there
     */
    fun type(text: String) = searchBar.onQueryChange(text)
}

/**
 * Search results for a query
 */
class TestSearchScreen internal constructor(
    private val viewModel: SearchViewModel,
) : OpenScreen() {

    /**
     * What the screen shows
     */
    val state: StateFlow<SearchUiState> = viewModel.state

    val searchBar = TestSearchBar(viewModel.tabSearchBarViewModel)

    override val stateFlows: List<StateFlow<*>> = listOf(state, searchBar.suggestions)

    /**
     * Scroll to the bottom of the results, loading the next page
     */
    fun scrollToEnd() = viewModel.onMoreSearchResultsNeeded()

    /**
     * Tap the filter chip for [type], including or leaving out tabs of that type
     */
    fun tapTypeChip(type: TabType) = viewModel.onTypeToggled(type)
}

/**
 * Every version of one song
 */
class TestSongVersionScreen internal constructor(
    private val viewModel: SongVersionViewModel,
) : OpenScreen() {

    /**
     * What the screen shows
     */
    val state: StateFlow<SongVersionUiState> = viewModel.state

    val searchBar = TestSearchBar(viewModel.tabSearchBarViewModel)

    override val stateFlows: List<StateFlow<*>> = listOf(state, searchBar.suggestions)

    /**
     * Tap the tab for [type], showing the versions of that type
     */
    fun chooseType(type: TabType) = viewModel.onTypeSelected(type)
}

/**
 * The Tabs Lite Pro account screen
 */
class TestAccountScreen internal constructor(
    private val viewModel: AccountViewModel,
) : OpenScreen() {

    /**
     * What the screen shows
     */
    val state: StateFlow<AccountUiState> = viewModel.state

    override val stateFlows: List<StateFlow<*>> = listOf(state)

    /**
     * Dismiss the error card
     */
    fun dismissError() = viewModel.dismissError()
}

/**
 * The advanced settings screen
 */
class TestAdvancedSettingsScreen internal constructor(
    private val viewModel: AdvancedSettingsViewModel,
) : OpenScreen() {

    /**
     * What the screen shows
     */
    val state: StateFlow<AdvancedSettingsUiState> = viewModel.state

    override val stateFlows: List<StateFlow<*>> = listOf(state)

    fun setAutoscrollButtonOpacity(opacity: Float) = viewModel.setAutoscrollButtonOpacity(opacity)
}

/**
 * Adding a song that doesn't exist yet
 */
class TestCreateSongScreen internal constructor(
    private val viewModel: CreateSongViewModel,
) : OpenScreen() {

    val state: StateFlow<CreateSongUiState> = viewModel.state

    override val stateFlows: List<StateFlow<*>> = listOf(state)

    /**
     * What's typed in the song name field
     */
    val songName: String get() = viewModel.songName

    fun typeSongName(name: String) = viewModel.songNameUpdated(name)

    /**
     * Type [name] into the artist field and leave it, which looks the artist up
     */
    fun enterArtist(name: String) = viewModel.artistNameUpdated(name)

    fun createArtist() = viewModel.createNewArtist()

    fun chooseGenre(genre: SongGenre) = viewModel.songGenreUpdated(genre)

    fun create() = viewModel.createSong()
}

/**
 * Writing a new version of a song
 */
class TestCreateTabScreen internal constructor(
    private val viewModel: CreateTabViewModel,
) : OpenScreen(), CreateTabActions by viewModel {

    val state: StateFlow<CreateTabUiState> = viewModel.state

    override val stateFlows: List<StateFlow<*>> = listOf(state)

    /**
     * The content in the text editor
     */
    val content: String get() = viewModel.content.text

    /**
     * Type [text] into the text editor, replacing what's there
     */
    fun typeContent(text: String) = viewModel.contentUpdated(TextFieldValue(text))
}

/**
 * A tab being viewed. Its view state is [ITabViewState]; the methods are what the user can do.
 */
class TestTabScreen internal constructor(
    private val viewModel: TabViewModel,
) : OpenScreen(), ITabViewState by viewModel {

    override val viewStates: List<Pair<Any, Class<*>>> = listOf(viewModel to ITabViewState::class.java)

    /**
     * Tap the heart, adding this tab to Favorites (or removing it if it's already there)
     */
    fun tapFavorite() = viewModel.onFavoriteButtonClick()

    /**
     * Tap one of the "Your rating" stars
     */
    fun rate(stars: Int) = viewModel.onRate(stars)

    /**
     * Pull down to reload the tab from the internet
     */
    fun reload() = viewModel.onReload()

    /**
     * Pick which instrument chord diagrams are shown for
     */
    fun chooseInstrument(instrument: Instrument) = viewModel.onInstrumentSelected(instrument)

    /**
     * Transpose the tab up a half step
     */
    fun transposeUp() = viewModel.onTransposeUpClick()

    /**
     * Press the autoscroll play/pause button
     */
    fun tapAutoscroll() = viewModel.onAutoscrollButtonClick()

    /**
     * Pick timed autoscroll or chord following with the toggle by the autoscroll button
     */
    fun chooseAutoscrollMode(mode: AutoscrollMode) = viewModel.onAutoscrollModeChange(mode)

    /**
     * Answer the request for the microphone
     */
    fun answerMicrophoneRequest(allow: Boolean) = viewModel.onMicrophonePermissionResult(allow)

    /**
     * Whether the screen wants to listen to the microphone
     */
    val wantsMicrophone get() = viewModel.wantsMicrophone

    /**
     * Add this tab to [playlist] with the Add to playlist dialog
     */
    fun addToPlaylist(playlist: Playlist) {
        viewModel.onAddPlaylistDialogPlaylistSelected(playlist)
        viewModel.onAddToPlaylist()
    }
}
