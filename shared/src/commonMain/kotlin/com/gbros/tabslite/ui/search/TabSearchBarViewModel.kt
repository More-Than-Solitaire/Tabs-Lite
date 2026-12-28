package com.gbros.tabslite.ui.search

import com.gbros.tabslite.utilities.AppLog
import com.gbros.tabslite.data.Settings
import com.gbros.tabslite.data.SettingsRepository
import com.gbros.tabslite.data.TabRepository
import com.gbros.tabslite.data.filter.SearchText
import com.gbros.tabslite.data.tab.TabType
import com.gbros.tabslite.data.playlist.TabSuggestion
import com.gbros.tabslite.utilities.TAG
import com.gbros.tabslite.utilities.TabsBackend
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

/** What the search bar suggests for its query */
data class SearchSuggestionsUiState(
    /** Up to 7 downloaded songs matching the query, with the playlist entry each is in, if any */
    val tabs: List<TabSuggestion> = emptyList(),
    /** Searches to suggest: song and artist names from tabslite.com for the query */
    val searches: List<String> = emptyList(),
)

/** The search bar several screens share, as part of the screen's view model, running in its [scope] */
@OptIn(ExperimentalCoroutinesApi::class)
class TabSearchBarViewModel(
    initialQuery: String = "",
    /** Where the suggestions are read and fetched */
    private val tabs: TabRepository,
    /** Where the kinds of tab searches look for are saved */
    private val settings: SettingsRepository,
    /** The owning screen's scope, so fetches stop when it closes */
    private val scope: CoroutineScope,
) {
    /** The screen keeps what the field shows itself, so typing never waits on this. */
    val query: String get() = queries.value

    /** The query in the search bar */
    private val queries = MutableStateFlow(initialQuery)

    /** The searches suggested last, kept on screen (those still matching) until the new query's arrive */
    private var shownSearches: List<String> = emptyList()

    /** What the search bar suggests for the current query */
    val suggestions: StateFlow<SearchSuggestionsUiState> = queries
        // "artist:oas" suggests what "oas" does
        .map(SearchText::withoutSyntax)
        .distinctUntilChanged()
        .flatMapLatest { query ->
            combine(tabs.tabSuggestions(query), tabs.searchSuggestions(query)) { tabSuggestions, stored ->
                // without this, the list would empty and refill on every key while each query's suggestions download
                val searches = if (query.isBlank()) emptyList() else stored ?: TabRepository.matchingSuggestions(shownSearches, query)
                shownSearches = searches
                SearchSuggestionsUiState(tabSuggestions, searches)
            }
        }
        .stateIn(scope, SharingStarted.WhileSubscribed(5_000), SearchSuggestionsUiState())

    /** The kinds of tab searches look for */
    val kinds: StateFlow<Set<TabType>> = settings.settings.map { it.searchTabTypes }
        .stateIn(scope, SharingStarted.WhileSubscribed(5_000), Settings().searchTabTypes)

    /** Adds [kind] to the ones searches look for, or leaves it out; the last one can't be left out */
    fun onKindToggled(kind: TabType) {
        scope.launch {
            val current = settings.current().searchTabTypes
            val updated = if (kind in current) current - kind else current + kind
            if (updated.isNotEmpty()) settings.setSearchTabTypes(updated)
        }
    }

    /** The user changed the query, rather than only the screen setting it with [showQuery] */
    var userEdited: Boolean = false
        private set

    /** The fetch of search suggestions for the latest query, or null before the first */
    private var fetching: Job? = null

    /** The user changed the query to [newQuery]: shows it, and fetches search suggestions for it once they pause */
    fun onQueryChange(newQuery: String) {
        userEdited = true
        queries.value = newQuery
        fetchSuggestions(newQuery, TYPING_PAUSE_MS)
    }

    /** Sets the query to [newQuery] without counting it as the user's change; its search suggestions wait for [onOpened] */
    fun showQuery(newQuery: String) {
        fetching?.cancel()
        queries.value = newQuery
    }

    /** The user opened the search bar: fetches search suggestions for the query it already has */
    fun onOpened() = fetchSuggestions(query, delayMs = 0)

    /** Fetches search suggestions for what was [typed] in [delayMs], in place of any fetch before; none for a blank one */
    private fun fetchSuggestions(typed: String, delayMs: Long) {
        fetching?.cancel()
        val query = SearchText.withoutSyntax(typed)
        if (query.isBlank()) return
        fetching = scope.launch {
            // each fetch is a request to the server, so typing a word doesn't make one per letter
            delay(delayMs)
            try {
                tabs.refreshSearchSuggestions(query)
            } catch (ex: TabsBackend.NoInternetException) {
                AppLog.i(TAG, "No internet connection for search suggestions: ${ex.message}")
            } catch (ex: CancellationException) {
                throw ex
            } catch (ex: Exception) {
                AppLog.w(TAG, "Couldn't fetch search suggestions", ex)
            }
        }
    }

    private companion object {
        /** How long after a key the user has paused typing, in ms; the same as the web's `SearchBox` */
        const val TYPING_PAUSE_MS = 200L
    }
}
