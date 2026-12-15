package com.gbros.tabslite.ui.search

import com.gbros.tabslite.ui.common.CreateOnWeb
import com.gbros.tabslite.utilities.AppLog
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.gbros.tabslite.data.AccountRepository
import com.gbros.tabslite.data.NowPlayingRepository
import com.gbros.tabslite.LoadingState
import com.gbros.tabslite.ui.common.Message
import com.gbros.tabslite.data.SettingsRepository
import com.gbros.tabslite.data.TabRepository
import com.gbros.tabslite.data.tab.SongSearchResult
import com.gbros.tabslite.data.tab.Tab
import com.gbros.tabslite.data.tab.TabType
import com.gbros.tabslite.data.tab.tabType
import com.gbros.tabslite.utilities.ErrorReports
import com.gbros.tabslite.utilities.TAG
import com.gbros.tabslite.utilities.TabsBackend
import com.gbros.tabslite.utilities.UsageMetrics
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flowOf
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
     * The songs found so far, each with how many versions of each type it has
     */
    val results: List<SongSearchResult> = emptyList(),

    /**
     * Which kinds of tab the results include, or null if this search doesn't let the user choose
     * (and the type filter isn't shown)
     */
    val selectedTypes: Set<TabType>? = null,

    /**
     * [LoadingState.Loading] while a page is being fetched, [LoadingState.Error] if the last fetch
     * failed
     */
    val loadingState: LoadingState = LoadingState.Loading,

    /**
     * Whether every page has been fetched, so there's no point asking for more
     */
    val allResultsLoaded: Boolean = false,

    /**
     * Whether this edition has accounts. Without them tabs are written on tabslite.com
     * ([com.gbros.tabslite.ui.common.CreateOnWeb.create]) instead of the create screen.
     */
    val accountsAvailable: Boolean = true,
) {
    /**
     * Where "Write a tab" goes without accounts (the website), or null for the app's own create screen
     */
    val createTabOnWebUrl: String? get() = if (accountsAvailable) null else CreateOnWeb.create(query)
}

/**
 * Search results for a query, or every song by an artist, fetched a page at a time
 *
 * @param [letUserChooseTypes] whether the user picks which kinds of tab to search for (saved in
 * their settings). If not, every kind the app can show is searched for.
 */
class SearchViewModel(
    private val query: String,
    private val artistId: String?,
    private val letUserChooseTypes: Boolean,
    private val tabs: TabRepository,
    private val settings: SettingsRepository,
    nowPlaying: NowPlayingRepository,
    private val account: AccountRepository,
    /** The artist's name when listing their songs, shown in the search bar since there is no query */
    artistName: String = "",
) : ViewModel() {

    private data class Pages(
        /**
         * Every tab on the pages loaded so far, in ranked order
         */
        val tabs: List<Tab> = emptyList(),
        val loadingState: LoadingState = LoadingState.Loading,
        val allLoaded: Boolean = false,
    )

    /**
     * The kinds of tab being searched for, or null until they're known
     */
    private val activeTypes = MutableStateFlow<Set<TabType>?>(null)

    /**
     * The search being shown, or null until the types are known. Replaced when the user changes them.
     */
    private var search: TabRepository.Search? = null

    private val pages = MutableStateFlow(Pages())

    private var pageJob: Job? = null

    /**
     * Tabs whose song is named exactly the query, or none when there's no query (an artist's songs)
     */
    private val exactMatches = if (query.isBlank()) flowOf(emptyList()) else tabs.observeExactMatches(query, allowPending = false)

    val state: StateFlow<SearchUiState> = combine(pages, activeTypes, exactMatches) { pages, types, exactMatches ->
        val active = types ?: TabType.DEFAULT_SEARCH_TYPES
        SearchUiState(
            query = query,
            // tabs named exactly the query include ones users created, which search doesn't return
            results = SongSearchResult.groupBySong(pages.tabs + exactMatches.filter { it.tabType in active }),
            selectedTypes = if (letUserChooseTypes) types else null,
            loadingState = pages.loadingState,
            allResultsLoaded = pages.allLoaded,
            accountsAvailable = account.accountsAvailable,
        )
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), SearchUiState(query = query, accountsAvailable = account.accountsAvailable))

    val tabSearchBarViewModel = TabSearchBarViewModel(initialQuery = query.ifBlank { artistName }, tabs = tabs, nowPlaying = nowPlaying, scope = viewModelScope)

    /**
     * Fetch the next page of results, unless one is already being fetched or there are no more. A
     * page that takes longer than 15 seconds is retried once. After a page fails this does nothing
     * until the user retries ([onRetry]), so a failing network isn't asked again and again.
     */
    fun onMoreSearchResultsNeeded() {
        if (pages.value.loadingState is LoadingState.Error) return
        loadNextPage()
    }

    /**
     * Try again to fetch the page that failed
     */
    fun onRetry() {
        if (pages.value.loadingState !is LoadingState.Error) return
        loadNextPage()
    }

    private fun loadNextPage() {
        val currentSearch = search ?: return  // the types aren't known yet
        if (pageJob?.isActive == true || pages.value.allLoaded) return
        pages.update { it.copy(loadingState = LoadingState.Loading) }
        pageJob = viewModelScope.launch {
            val loadingState = try {
                val page = withTimeoutOrNull(PAGE_TIMEOUT) { currentSearch.nextPage() }
                    ?: withTimeoutOrNull(PAGE_TIMEOUT) { currentSearch.nextPage() }
                when {
                    page == null -> LoadingState.Error(Message.SearchTimeout)
                    page.isEmpty() -> {
                        pages.update { it.copy(allLoaded = true) }
                        LoadingState.Success
                    }
                    else -> {
                        pages.update { it.copy(tabs = it.tabs + page) }
                        LoadingState.Success
                    }
                }
            } catch (ex: CancellationException) {
                throw ex
            } catch (ex: TabsBackend.NoInternetException) {
                LoadingState.Error(Message.SearchNoInternet)
            } catch (ex: Exception) {
                ErrorReports.unexpected(TAG, "Unexpected error loading search results: ${ex.message}", ex, "search.load")
                LoadingState.Error(Message.SearchUnexpectedError)
            }
            pages.update { it.copy(loadingState = loadingState) }
        }
    }

    /**
     * Include or leave out [type] in the results, and remember the choice for later searches. The
     * last selected type can't be left out.
     */
    fun onTypeToggled(type: TabType) {
        if (!letUserChooseTypes) return
        val current = activeTypes.value ?: return
        val updated = if (type in current) current - type else current + type
        if (updated.isEmpty()) return

        startSearch(updated)
        viewModelScope.launch { settings.setSearchTabTypes(updated) }
    }

    /**
     * Replace the shown results with a new search for [types]
     */
    private fun startSearch(types: Set<TabType>) {
        pageJob?.cancel()  // a page of the old search is no use
        search = tabs.search(query, artistId, types)
        activeTypes.value = types
        pages.value = Pages()
        onMoreSearchResultsNeeded()
    }

    init {
        UsageMetrics.searchScreenOpened(if (artistId != null) "artist" else "title")

        if (query.isNotBlank()) viewModelScope.launch {
            // best effort: the main search results don't depend on this
            try {
                tabs.refreshExactMatches(query, allowPending = false)
            } catch (ex: CancellationException) {
                throw ex
            } catch (ex: Exception) {
                AppLog.w(TAG, "Couldn't fetch exact song name matches", ex)
            }
        }

        // load the first page
        if (letUserChooseTypes) {
            viewModelScope.launch { startSearch(settings.current().searchTabTypes) }
        } else {
            startSearch(TabType.entries.toSet())
        }
    }

    companion object {
        private val PAGE_TIMEOUT = 15.seconds
    }
}
