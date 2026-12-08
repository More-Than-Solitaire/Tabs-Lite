package com.gbros.tabslite.ui.search

import android.util.Log
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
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
)

/**
 * The search bar at the top of several screens ([TabsSearchBar]). Part of the screen's view model,
 * running in its [scope].
 */
@OptIn(ExperimentalCoroutinesApi::class)
class TabSearchBarViewModel(
    initialQuery: String = "",
    private val tabs: TabRepository,
    nowPlaying: NowPlayingRepository,
    /**
     * Where suggestions are fetched: the owning screen's scope, so fetches stop when it closes
     */
    private val scope: CoroutineScope,
) {
    /**
     * The query in the search bar. Compose state rather than a flow, so the text field always shows
     * what was just typed.
     */
    var query: String by mutableStateOf(initialQuery)
        private set

    private val queries = MutableStateFlow(initialQuery)

    private val librarySuggestions = queries.flatMapLatest { query ->
        combine(tabs.tabSuggestions(query), tabs.searchSuggestions(query)) { tabSuggestions, searches -> SearchSuggestionsUiState(tabSuggestions, searches) }
    }

    val suggestions: StateFlow<SearchSuggestionsUiState> = combine(librarySuggestions, queries, nowPlaying.suggestedTrack) { library, query, track ->
        library.copy(nowPlaying = track?.suggestionsFor(query).orEmpty())
    }
        .stateIn(scope, SharingStarted.WhileSubscribed(5_000), SearchSuggestionsUiState())

    /**
     * Show [newQuery] and fetch search suggestions for it
     */
    fun onQueryChange(newQuery: String) {
        query = newQuery
        queries.value = newQuery

        scope.launch {
            try {
                tabs.refreshSearchSuggestions(newQuery)
            } catch (ex: TabsBackend.NoInternetException) {
                Log.i(TAG, "No internet connection for search suggestions: ${ex.message}")
            } catch (ex: CancellationException) {
                throw ex
            } catch (ex: Exception) {
                Log.w(TAG, "Couldn't fetch search suggestions for '$newQuery'", ex)
            }
        }
    }

    init {
        onQueryChange(initialQuery)  // preload search suggestions for the initial query
    }
}
