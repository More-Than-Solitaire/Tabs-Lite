package com.gbros.tabslite.ui.search

import android.util.Log
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.gbros.tabslite.LoadingState
import com.gbros.tabslite.R
import com.gbros.tabslite.data.TabRepository
import com.gbros.tabslite.data.tab.Tab
import com.gbros.tabslite.utilities.TAG
import com.gbros.tabslite.utilities.TabsBackend
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull
import kotlin.time.Duration.Companion.seconds

/**
 * What the search results screen shows
 */
data class SearchUiState(
    /**
     * The query being searched (empty when listing an artist's songs)
     */
    val query: String = "",

    /**
     * The results so far, one per song
     */
    val results: List<Tab> = emptyList(),

    /**
     * [LoadingState.Loading] while a page is being fetched, [LoadingState.Error] if the last fetch
     * failed
     */
    val loadingState: LoadingState = LoadingState.Loading,

    /**
     * Whether every page has been fetched, so there's no point asking for more
     */
    val allResultsLoaded: Boolean = false,
)

/**
 * Search results for a query, or every song by an artist, fetched a page at a time
 */
class SearchViewModel(
    private val query: String,
    artistId: String?,
    private val allowPending: Boolean,
    private val tabs: TabRepository,
) : ViewModel() {

    private data class Pages(val results: List<Tab> = emptyList(), val loadingState: LoadingState = LoadingState.Loading, val allLoaded: Boolean = false)

    private val search = tabs.search(query, artistId)

    private val pages = MutableStateFlow(Pages())

    private var pageJob: Job? = null

    val state: StateFlow<SearchUiState> = combine(pages, tabs.observeExactMatches(query, allowPending)) { pages, exactMatches ->
        SearchUiState(
            query = query,
            // tabs named exactly the query include ones users created, which search doesn't return.
            // Exact matches are every version, so keep one per song like the search results
            results = (pages.results + exactMatches).distinctBy { it.songId },
            loadingState = pages.loadingState,
            allResultsLoaded = pages.allLoaded,
        )
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), SearchUiState(query = query))

    val tabSearchBarViewModel = TabSearchBarViewModel(initialQuery = query, tabs = tabs, scope = viewModelScope)

    /**
     * Fetch the next page of results, unless one is already being fetched or there are no more. A
     * page that takes longer than 15 seconds is retried once.
     */
    fun onMoreSearchResultsNeeded() {
        if (pageJob?.isActive == true || pages.value.allLoaded) return
        pages.update { it.copy(loadingState = LoadingState.Loading) }
        pageJob = viewModelScope.launch {
            val loadingState = try {
                val page = withTimeoutOrNull(PAGE_TIMEOUT) { search.nextPage() }
                    ?: withTimeoutOrNull(PAGE_TIMEOUT) { search.nextPage() }
                when {
                    page == null -> LoadingState.Error(R.string.message_search_timeout)
                    page.isEmpty() -> {
                        pages.update { it.copy(allLoaded = true) }
                        LoadingState.Success
                    }
                    else -> {
                        pages.update { it.copy(results = (it.results + page).distinct()) }
                        LoadingState.Success
                    }
                }
            } catch (ex: CancellationException) {
                throw ex
            } catch (ex: TabsBackend.NoInternetException) {
                LoadingState.Error(R.string.message_search_no_internet)
            } catch (ex: Exception) {
                Log.e(TAG, "Unexpected error loading search results: ${ex.message}", ex)
                LoadingState.Error(R.string.message_search_unexpected_error)
            }
            pages.update { it.copy(loadingState = loadingState) }
        }
    }

    init {
        viewModelScope.launch {
            // best effort: the main search results don't depend on this
            try {
                tabs.refreshExactMatches(query, allowPending)
            } catch (ex: CancellationException) {
                throw ex
            } catch (ex: Exception) {
                Log.w(TAG, "Couldn't fetch exact song name matches for '$query'", ex)
            }
        }

        onMoreSearchResultsNeeded()  // preload the first page
    }

    companion object {
        private val PAGE_TIMEOUT = 15.seconds
    }
}
