package com.gbros.tabslite.ui.search

import com.gbros.tabslite.utilities.AppLog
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

/** What the search bar suggests for its query */
data class SearchSuggestionsUiState(
    /** Up to 7 downloaded songs matching the query, with the playlist entry each is in, if any */
    val tabs: List<TabSuggestion> = emptyList(),
    /** Searches to suggest: the stored suggestions that match the query */
    val searches: List<String> = emptyList(),
)

/** The search bar several screens share, as part of the screen's view model, running in its [scope] */
@OptIn(ExperimentalCoroutinesApi::class)
class TabSearchBarViewModel(
    initialQuery: String = "",
    /** Where the suggestions are read and fetched */
    private val tabs: TabRepository,
    /** The owning screen's scope, so fetches stop when it closes */
    private val scope: CoroutineScope,
) {
    /** The screen keeps what the field shows itself, so typing never waits on this. */
    val query: String get() = queries.value

    /** The query in the search bar */
    private val queries = MutableStateFlow(initialQuery)

    /** What the search bar suggests for the current query */
    val suggestions: StateFlow<SearchSuggestionsUiState> = queries
        .flatMapLatest { query ->
            combine(tabs.tabSuggestions(query), tabs.searchSuggestions(query)) { tabSuggestions, searches -> SearchSuggestionsUiState(tabSuggestions, searches) }
        }
        .stateIn(scope, SharingStarted.WhileSubscribed(5_000), SearchSuggestionsUiState())

    /** The user changed the query, rather than only the screen setting it with [showQuery] */
    var userEdited: Boolean = false
        private set

    /** The user changed the query to [newQuery]: shows it and fetches search suggestions for it */
    fun onQueryChange(newQuery: String) {
        userEdited = true
        showQuery(newQuery)
    }

    /** Sets the query to [newQuery] without counting it as the user's change, and fetches search suggestions for it */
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
        showQuery(initialQuery)
    }
}
