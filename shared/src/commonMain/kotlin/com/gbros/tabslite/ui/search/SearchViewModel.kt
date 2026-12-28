package com.gbros.tabslite.ui.search

import kotlinx.coroutines.flow.Flow
import com.gbros.tabslite.data.tag.TagRepository
import com.gbros.tabslite.data.tag.SongTag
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

/** What the search results screen shows */
data class SearchUiState(
    /** Empty when listing an artist's songs */
    val query: String = "",
    /** The songs found so far, plus stored approved tabs of the searched types whose song is named exactly the query */
    val results: List<SongSearchResult> = emptyList(),
    /** The tags the results have; with any, the results are [taggedTabs] instead of [results] */
    val tags: List<SongTag> = emptyList(),
    /** The tabs on this device that have all of [tags] and match [query] */
    val taggedTabs: List<Tab> = emptyList(),
    /** Whether only the user's tagged songs were searched, on this device */
    val isTagSearch: Boolean = false,

    /** Null if this search doesn't let the user choose (and the type filter isn't shown) */
    val selectedTypes: Set<TabType>? = null,
    /** [LoadingState.Loading] while a page is being fetched, [LoadingState.Error] if the last fetch failed */
    val loadingState: LoadingState = LoadingState.Loading,
    /** Whether every page has been fetched, so there's no point asking for more */
    val allResultsLoaded: Boolean = false,
    /** Whether this edition has accounts */
    val accountsAvailable: Boolean = true,
) {
    /** Whether every result has shown but some kinds of tab were left out, so searching all of them may find more */
    val canSearchAllTypes: Boolean
        get() = allResultsLoaded && loadingState is LoadingState.Success && selectedTypes != null && selectedTypes.size < TabType.entries.size

    /** Null for the app's own create screen */
    val createTabOnWebUrl: String? get() = if (accountsAvailable) null else CreateOnWeb.create(query)
}

/** Searches for the kinds of tab the user picks, which their settings keep */
class SearchViewModel(
    /** What's searched for; empty when listing an artist's songs */
    private val query: String,
    /** The artist whose songs are listed, or null for a search by query */
    private val artistId: String?,
    /** Runs the search and finds tabs named exactly the query */
    private val tabs: TabRepository,
    /** The user's tags, to find the songs with [tagIds] */
    private val songTags: TagRepository,
    /** Where the kinds of tab the user chose are saved */
    private val settings: SettingsRepository,
    /** Says whether this edition has accounts */
    private val account: AccountRepository,
    /** Shown in the search bar when listing an artist's songs, since there is no query */
    artistName: String = "",
    /** The IDs of tags every result must have; with any, only this device's tagged songs are searched, and nothing is sent */
    private val tagIds: Set<Int> = emptySet(),
) : ViewModel() {

    /** The results loaded so far and whether more are being fetched */
    private data class Pages(
        /** In ranked order */
        val tabs: List<Tab> = emptyList(),
        /** [LoadingState.Loading] while a page is being fetched, [LoadingState.Error] if the last fetch failed */
        val loadingState: LoadingState = LoadingState.Loading,
        /** Whether the search returned an empty page, so there are no more */
        val allLoaded: Boolean = false,
    )

    /** Null until they're known */
    private val activeTypes = MutableStateFlow<Set<TabType>?>(null)

    /** Null until the types are known */
    private var search: TabRepository.Search? = null

    /** The results loaded so far, emptied when a new search starts */
    private val pages = MutableStateFlow(Pages())

    /** The page being fetched, or null if none has been started */
    private var pageJob: Job? = null

    /** Stored tabs whose song is named exactly the query, or none when there's no query */
    private val exactMatches = if (query.isBlank() || tagIds.isNotEmpty()) flowOf(emptyList()) else tabs.observeExactMatches(query, allowPending = false)

    /** What the search results screen shows */
    val state: StateFlow<SearchUiState> = (if (tagIds.isEmpty()) onlineSearch() else tagSearch())
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), SearchUiState(query = query, isTagSearch = tagIds.isNotEmpty(), accountsAvailable = account.accountsAvailable))

    /** The user's songs with every tag of [tagIds] that match [query] */
    private fun tagSearch(): Flow<SearchUiState> = combine(songTags.tags, songTags.search(tagIds, query)) { tags, songs ->
        SearchUiState(
            query = query,
            tags = tags.filter { it.tagId in tagIds },
            taggedTabs = songs,
            isTagSearch = true,
            loadingState = LoadingState.Success,
            allResultsLoaded = true,
            accountsAvailable = account.accountsAvailable,
        )
    }

    /** The results of tabslite.com's search */
    private fun onlineSearch(): Flow<SearchUiState> = combine(pages, activeTypes, exactMatches) { pages, types, exactMatches ->
        val active = types ?: TabType.DEFAULT_SEARCH_TYPES
        SearchUiState(
            query = query,
            // tabs named exactly the query include ones users created, which search doesn't return
            results = SongSearchResult.groupBySong(pages.tabs + exactMatches.filter { it.tabType in active }),
            selectedTypes = types,
            loadingState = pages.loadingState,
            allResultsLoaded = pages.allLoaded,
            accountsAvailable = account.accountsAvailable,
        )
    }

    /** The search bar, starting with the query (or the artist's name when listing their songs) */
    val tabSearchBarViewModel = TabSearchBarViewModel(initialQuery = query.ifBlank { artistName }, tabs = tabs, tags = songTags, settings = settings, scope = viewModelScope, initialTagIds = tagIds)

    /**
     * After a page fails this does nothing until the user retries ([onRetry]), so a failing network
     * isn't asked again and again.
     */
    fun onMoreSearchResultsNeeded() {
        if (pages.value.loadingState is LoadingState.Error) return
        loadNextPage()
    }

    /** Tries again to fetch the page that failed; does nothing unless the last fetch failed */
    fun onRetry() {
        if (pages.value.loadingState !is LoadingState.Error) return
        loadNextPage()
    }

    /** Fetches the next page, unless the types aren't known yet, a page is being fetched or there are no more */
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
        val current = activeTypes.value ?: return
        val updated = if (type in current) current - type else current + type
        if (updated.isEmpty()) return

        startSearch(updated)
        viewModelScope.launch { settings.setSearchTabTypes(updated) }
    }

    /** Searches again for every kind of tab, for this search only: the saved kinds stay what the user picked */
    fun onSearchAllTypes() {
        if (activeTypes.value == null) return
        startSearch(TabType.entries.toSet())
    }

    /** Replaces the shown results with a new search for [types] */
    private fun startSearch(types: Set<TabType>) {
        pageJob?.cancel()  // a page of the old search is no use
        search = tabs.search(query, artistId, types)
        activeTypes.value = types
        pages.value = Pages()
        onMoreSearchResultsNeeded()
    }

    init {
        UsageMetrics.searchScreenOpened(if (tagIds.isNotEmpty()) "tag" else if (artistId != null) "artist" else "title")

        if (query.isNotBlank() && tagIds.isEmpty()) viewModelScope.launch {
            // best effort: the main search results don't depend on this
            try {
                tabs.refreshExactMatches(query, allowPending = false)
            } catch (ex: CancellationException) {
                throw ex
            } catch (ex: Exception) {
                AppLog.w(TAG, "Couldn't fetch exact song name matches", ex)
            }
        }

        if (tagIds.isEmpty()) viewModelScope.launch { startSearch(settings.current().searchTabTypes) }
    }

    companion object {
        /** How long a page may take before it's tried again once, then shown as timed out */
        private val PAGE_TIMEOUT = 15.seconds
    }
}
