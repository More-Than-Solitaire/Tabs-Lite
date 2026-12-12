package com.gbros.tabslite.ui.search

import com.gbros.tabslite.utilities.AppLog
import com.gbros.tabslite.data.NowPlayingRepository
import com.gbros.tabslite.data.TabRepository
import com.gbros.tabslite.data.playlist.TabSuggestion
import com.gbros.tabslite.utilities.TAG
import com.gbros.tabslite.utilities.TabsBackend
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

/**
 * What the search bar suggests for its query
 */
data class SearchSuggestionsUiState(
    /**
     * Up to 7 downloaded songs matching the query, with the playlist entry each is in, if any
     */
    val tabs: List<TabSuggestion> = emptyList(),

    /**
     * Searches to suggest
     */
    val searches: List<String> = emptyList(),

    /**
     * Searches for the song another app is playing that match the query (all of them while it's
     * empty), if the user has turned that on
     */
    val nowPlaying: List<String> = emptyList(),

    /**
     * Whether to show the banner offering to suggest the song that's playing
     */
    val offerNowPlaying: Boolean = false,

    /**
     * Whether turning on suggesting the song that's playing also needs the user to give
     * notification access in the system settings
     */
    val nowPlayingNeedsAccess: Boolean = false,
)

/**
 * The search bar at the top of several screens ([TabsSearchBar]). Part of the screen's view model,
 * running in its [scope].
 */
@OptIn(ExperimentalCoroutinesApi::class)
class TabSearchBarViewModel(
    initialQuery: String = "",
    private val tabs: TabRepository,
    private val nowPlaying: NowPlayingRepository,
    /**
     * Where suggestions are fetched: the owning screen's scope, so fetches stop when it closes
     */
    private val scope: CoroutineScope,
) {
    /**
     * The query in the search bar, as last reported with [onQueryChange]. The screen keeps what the field shows
     * itself, so typing never waits on this.
     */
    val query: String get() = queries.value

    private val queries = MutableStateFlow(initialQuery)

    private val librarySuggestions = queries.flatMapLatest { query ->
        combine(tabs.tabSuggestions(query), tabs.searchSuggestions(query)) { tabSuggestions, searches -> SearchSuggestionsUiState(tabSuggestions, searches) }
    }

    val suggestions: StateFlow<SearchSuggestionsUiState> = combine(
        librarySuggestions,
        queries,
        nowPlaying.suggestedTrack,
        nowPlaying.offerBanner,
        nowPlaying.hasAccess,
    ) { library, query, track, offer, hasAccess ->
        library.copy(nowPlaying = track?.suggestionsFor(query).orEmpty(), offerNowPlaying = offer, nowPlayingNeedsAccess = !hasAccess)
    }
        .stateIn(scope, SharingStarted.WhileSubscribed(5_000), SearchSuggestionsUiState())

    /**
     * Turn on suggesting the song that's playing, from the banner. If notification access is
     * missing, the screen also sends the user to the system settings for it.
     */
    fun onTurnOnNowPlaying() {
        scope.launch { nowPlaying.setSuggestNowPlaying(true) }
    }

    /**
     * Close the banner offering to suggest the song that's playing, for good
     */
    fun onDismissNowPlayingBanner() {
        scope.launch { nowPlaying.dismissBanner() }
    }

    /**
     * Whether the user has changed the query (typed, cleared it, ...), rather than only the screen
     * setting it with [showQuery]
     */
    var userEdited: Boolean = false
        private set

    /**
     * The user changed the query to [newQuery]: show it and fetch search suggestions for it
     */
    fun onQueryChange(newQuery: String) {
        userEdited = true
        showQuery(newQuery)
    }

    /**
     * The screen sets the query to [newQuery] itself (not the user): show it and fetch search
     * suggestions for it
     */
    fun showQuery(newQuery: String) {
        queries.value = newQuery

        scope.launch {
            try {
                tabs.refreshSearchSuggestions(newQuery)
            } catch (ex: TabsBackend.NoInternetException) {
                AppLog.i(TAG, "No internet connection for search suggestions: ${ex.message}")
            } catch (ex: CancellationException) {
                throw ex
            } catch (ex: Exception) {
                AppLog.w(TAG, "Couldn't fetch search suggestions", ex)
            }
        }
    }

    init {
        showQuery(initialQuery)  // preload search suggestions for the initial query
    }
}
