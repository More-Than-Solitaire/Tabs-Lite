package com.gbros.tabslite.testing

import androidx.lifecycle.LiveData
import androidx.lifecycle.Observer
import com.gbros.tabslite.data.ThemeSelection
import com.gbros.tabslite.data.chord.Instrument
import com.gbros.tabslite.data.playlist.Playlist
import com.gbros.tabslite.view.homescreen.IHomeViewState
import com.gbros.tabslite.view.playlists.IPlaylistViewState
import com.gbros.tabslite.view.searchresultsonglist.ISearchViewState
import com.gbros.tabslite.view.songlist.ISongListViewState
import com.gbros.tabslite.view.songlist.SortBy
import com.gbros.tabslite.view.tabview.ITabViewState
import com.gbros.tabslite.viewmodel.HomeViewModel
import com.gbros.tabslite.viewmodel.PlaylistViewModel
import com.gbros.tabslite.viewmodel.SearchViewModel
import com.gbros.tabslite.viewmodel.TabViewModel

/**
 * A screen the test has opened. While open, it observes all of its view state, like the composable
 * does while it's visible (some state is only computed while observed, and some actions read it).
 */
abstract class OpenScreen {
    /**
     * The view state objects whose `LiveData` this screen shows, with the interface that defines it
     */
    protected abstract val viewStates: List<Pair<Any, Class<*>>>

    private val observed = mutableListOf<LiveData<*>>()
    private val observer = Observer<Any?> { }

    internal fun startObserving() {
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
     * Change how the Favorites list is sorted
     */
    fun sortFavorites(sortBy: SortBy) = viewModel.favoriteSongListViewModel.onSortSelectionChange(sortBy)

    /**
     * Create a new, empty playlist from the Playlists tab
     */
    fun createPlaylist(title: String, description: String = "") = viewModel.createPlaylist(title, description)
}

/**
 * A playlist. Its view state is [IPlaylistViewState].
 */
class TestPlaylistScreen internal constructor(
    private val viewModel: PlaylistViewModel,
) : OpenScreen(), IPlaylistViewState by viewModel {

    override val viewStates: List<Pair<Any, Class<*>>> = listOf(viewModel to IPlaylistViewState::class.java)

    /**
     * Drag the song at [fromIndex] to [toIndex]
     */
    fun drag(fromIndex: Int, toIndex: Int) = viewModel.reorderPlaylistEntry(fromIndex, toIndex)

    /**
     * Remove the song at [index] from the playlist
     */
    fun remove(index: Int) = viewModel.entryRemoved(songs.value!![index].entry)
}

/**
 * Search results for a query. Its view state is [ISearchViewState].
 */
class TestSearchScreen internal constructor(
    private val viewModel: SearchViewModel,
) : OpenScreen(), ISearchViewState by viewModel {

    override val viewStates: List<Pair<Any, Class<*>>> = listOf(viewModel to ISearchViewState::class.java)

    /**
     * Scroll to the bottom of the results, loading the next page
     */
    fun scrollToEnd() = viewModel.onMoreSearchResultsNeeded()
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
     * Add this tab to [playlist] with the Add to playlist dialog
     */
    fun addToPlaylist(playlist: Playlist) {
        viewModel.onAddPlaylistDialogPlaylistSelected(playlist)
        viewModel.onAddToPlaylist()
    }
}
