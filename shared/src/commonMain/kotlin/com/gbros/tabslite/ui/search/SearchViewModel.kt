package com.gbros.tabslite.ui.search

import com.gbros.tabslite.ui.common.CreateOnWeb
import com.gbros.tabslite.utilities.AppLog
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.gbros.tabslite.data.AccountRepository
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

data class SearchUiState(
    /** Empty when listing an artist's songs */
    val query: String = "",
    val results: List<SongSearchResult> = emptyList(),

    /** Null if this search doesn't let the user choose (and the type filter isn't shown) */
    val selectedTypes: Set<TabType>? = null,
    val loadingState: LoadingState = LoadingState.Loading,
    val allResultsLoaded: Boolean = false,
    val accountsAvailable: Boolean = true,
) {
    /** Null for the app's own create screen */
    val createTabOnWebUrl: String? get() = if (accountsAvailable) null else CreateOnWeb.create(query)
}

/** Without [letUserChooseTypes], every kind of tab the app can show is searched for. */
class SearchViewModel(
    private val query: String,
    private val artistId: String?,
    private val letUserChooseTypes: Boolean,
    private val tabs: TabRepository,
    private val settings: SettingsRepository,
    private val account: AccountRepository,
    /** Shown in the search bar when listing an artist's songs, since there is no query */
    artistName: String = "",
) : ViewModel() {

    private data class Pages(
        /** In ranked order */
        val tabs: List<Tab> = emptyList(),
        val loadingState: LoadingState = LoadingState.Loading,
        val allLoaded: Boolean = false,
    )

    /** Null until they're known */
    private val activeTypes = MutableStateFlow<Set<TabType>?>(null)

    /** Null until the types are known */
    private var search: TabRepository.Search? = null

    private val pages = MutableStateFlow(Pages())

    private var pageJob: Job? = null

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

    val tabSearchBarViewModel = TabSearchBarViewModel(initialQuery = query.ifBlank { artistName }, tabs = tabs, scope = viewModelScope)

    /**
     * After a page fails this does nothing until the user retries ([onRetry]), so a failing network
     * isn't asked again and again.
     */
    fun onMoreSearchResultsNeeded() {
        if (pages.value.loadingState is LoadingState.Error) return
        loadNextPage()
    }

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

    /** The last selected type can't be left out. */
    fun onTypeToggled(type: TabType) {
        if (!letUserChooseTypes) return
        val current = activeTypes.value ?: return
        val updated = if (type in current) current - type else current + type
        if (updated.isEmpty()) return

        startSearch(updated)
        viewModelScope.launch { settings.setSearchTabTypes(updated) }
    }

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
