package com.gbros.tabslite.viewmodel

import android.util.Log
import androidx.lifecycle.MutableLiveData
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.gbros.tabslite.LoadingState
import com.gbros.tabslite.R
import com.gbros.tabslite.data.SettingsRepository
import com.gbros.tabslite.data.TabRepository
import com.gbros.tabslite.data.tab.SongSearchResult
import com.gbros.tabslite.data.tab.Tab
import com.gbros.tabslite.data.tab.TabType
import com.gbros.tabslite.data.tab.tabType
import com.gbros.tabslite.utilities.TabsBackend
import com.gbros.tabslite.utilities.TAG
import com.gbros.tabslite.view.searchresultsonglist.ISearchViewState
import dagger.assisted.Assisted
import dagger.assisted.AssistedFactory
import dagger.assisted.AssistedInject
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlin.time.Duration.Companion.seconds

/**
 * @param [letUserChooseTypes] whether the user picks which kinds of tab to search for (saved in
 * their settings). If not, every kind the app can show is searched for.
 */
@HiltViewModel(assistedFactory = SearchViewModel.SearchViewModelFactory::class)
class SearchViewModel
@AssistedInject constructor(
    @Assisted("query") override val query: String,
    @Assisted("artistId") val artistId: String?,
    @Assisted("allowPending") private val allowPending: Boolean,
    @Assisted("letUserChooseTypes") private val letUserChooseTypes: Boolean,
    @Assisted private val tabs: TabRepository,
    @Assisted private val settings: SettingsRepository,
    @Assisted private val ioDispatcher: CoroutineDispatcher = Dispatchers.IO,
) : ViewModel(), ISearchViewState {

    //#region dependency injection factory

    @AssistedFactory
    interface SearchViewModelFactory {
        fun create(
            @Assisted("query") query: String,
            @Assisted("artistId") artistId: String?,
            @Assisted("allowPending") allowPending: Boolean,
            @Assisted("letUserChooseTypes") letUserChooseTypes: Boolean,
            tabs: TabRepository,
            settings: SettingsRepository,
            ioDispatcher: CoroutineDispatcher = Dispatchers.IO,
        ): SearchViewModel
    }

    //#endregion

    //#region view state

    override val results: MutableLiveData<List<SongSearchResult>> = MutableLiveData(listOf())

    override val selectedTypes: MutableLiveData<Set<TabType>?> = MutableLiveData(null)

    /**
     * The current state of this search. Will be [LoadingState.Loading] if more search results are
     * being fetched, [LoadingState.Success] if the load process is complete
     */
    override val searchState: MutableLiveData<LoadingState> = MutableLiveData(LoadingState.Loading)

    /**
     * Whether the complete set of search results has already been loaded. Used to disable trying to
     * load more search results
     */
    override val allResultsLoaded: MutableLiveData<Boolean> = MutableLiveData(false)

    //#endregion

    //#region private data

    /**
     * The search being shown, or null until the types to search for are known. Replaced when the
     * user changes the types.
     */
    @Volatile
    private var search: TabRepository.Search? = null

    /**
     * The kinds of tab [search] returns
     */
    @Volatile
    private var activeTypes: Set<TabType> = TabType.DEFAULT_SEARCH_TYPES

    /**
     * Every tab on the pages of [search] loaded so far, in ranked order
     */
    private val pageTabs = mutableListOf<Tab>()

    /**
     * Tabs whose song is named exactly [query], of every type
     */
    @Volatile
    private var exactMatchTabs: List<Tab> = emptyList()

    private var searchMutex = Mutex(locked = false)

    private val exactMatches = tabs.observeExactMatches(query, allowPending)

    //#endregion

    //#region public data

    val tabSearchBarViewModel = TabSearchBarViewModel(
        initialQuery = query,
        tabs = tabs,
        scope = viewModelScope,
    )

    //#endregion

    //#region public methods

    /**
     * Load another page of search results. Uses a mutex lock to only fetch a single page of results
     * at a time. On completion, sets [searchState] to [LoadingState.Success] (or [LoadingState.Error]
     * on error)
     */
    fun onMoreSearchResultsNeeded(retryOnTimeout: Boolean = true) {
        val currentSearch = search ?: return  // not started yet
        if (searchMutex.tryLock()) {  // only fetch one page of search results at a time
            val fetchSearchResultsJob = CoroutineScope(ioDispatcher).async {
                searchState.postValue(LoadingState.Loading)
                val newSearchResults = currentSearch.nextPage()
                if (currentSearch !== search) return@async  // the user changed the types meanwhile

                if (newSearchResults.isNotEmpty()) {
                    synchronized(pageTabs) { pageTabs.addAll(newSearchResults) }
                    publishResults()
                } else {
                    allResultsLoaded.postValue(true)
                }
            }
            fetchSearchResultsJob.invokeOnCompletion { ex ->
                if (currentSearch !== search) {
                    // this page was for a search that's been replaced; load the new one instead
                    searchMutex.unlock()
                    onMoreSearchResultsNeeded()
                    return@invokeOnCompletion
                }

                when (ex) {
                    null -> {
                        // success
                        searchState.postValue(LoadingState.Success)
                    }
                    is TabsBackend.NoInternetException -> {
                        searchState.postValue(LoadingState.Error(R.string.message_search_no_internet))
                    }
                    is CancellationException -> {
                        // probably job was cancelled due to timeout (see below)
                        searchState.postValue(LoadingState.Error(R.string.message_search_timeout))
                    }
                    else -> {
                        searchState.postValue(LoadingState.Error(R.string.message_search_unexpected_error))
                        Log.e(TAG, "Unexpected error loading search results: ${ex.message}", ex)
                    }
                }

                searchMutex.unlock()
            }

            // as a backup, if search takes more than 15 seconds to load, cancel and retry
            val searchTimeoutJob = CoroutineScope(ioDispatcher).async {
                // wait 15 seconds before cancelling the search job
                delay(15.seconds)
            }
            searchTimeoutJob.invokeOnCompletion {
                // the search job has been given 15 seconds. If it's still running, cancel.
                if (!fetchSearchResultsJob.isCompleted) {
                    fetchSearchResultsJob.cancel("Timeout while waiting for search results.")

                    if (retryOnTimeout) {
                        // retry once more
                        onMoreSearchResultsNeeded(retryOnTimeout = false)
                    }
                }
            }
        }
    }

    /**
     * Include or leave out [type] in the results, and remember the choice for later searches. The
     * last selected type can't be left out.
     */
    fun onTypeToggled(type: TabType) {
        if (!letUserChooseTypes) return
        val updated = if (type in activeTypes) activeTypes - type else activeTypes + type
        if (updated.isEmpty()) return

        startSearch(updated)
        viewModelScope.launch(ioDispatcher) { settings.setSearchTabTypes(updated) }
    }

    //#endregion

    //#region private methods

    /**
     * Replace the shown results with a new search for [types]
     */
    private fun startSearch(types: Set<TabType>) {
        activeTypes = types
        if (letUserChooseTypes) selectedTypes.postValue(types)
        synchronized(pageTabs) { pageTabs.clear() }
        search = tabs.search(query, artistId, types)
        publishResults()
        allResultsLoaded.postValue(false)
        onMoreSearchResultsNeeded()
    }

    /**
     * Show the songs found so far
     */
    private fun publishResults() {
        val found = synchronized(pageTabs) { pageTabs.toList() }
        val exact = exactMatchTabs.filter { it.tabType in activeTypes }
        results.postValue(SongSearchResult.groupBySong(found + exact))
    }

    //#endregion

    //#region init

    init {
        viewModelScope.launch {
            // fetch exact matches for the query. Best effort: the main search results don't depend on this
            try {
                tabs.refreshExactMatches(query, allowPending)
            } catch (ex: CancellationException) {
                throw ex
            } catch (ex: Exception) {
                Log.w(TAG, "Couldn't fetch exact song name matches for '$query'", ex)
            }
        }

        viewModelScope.launch {
            exactMatches.collect {
                exactMatchTabs = it
                publishResults()
            }
        }

        // load the first page of search results
        if (letUserChooseTypes) {
            viewModelScope.launch {
                startSearch(settings.current().searchTabTypes)
            }
        } else {
            startSearch(TabType.entries.toSet())
        }
    }

    //#endregion
}
