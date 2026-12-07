package com.gbros.tabslite.view.searchresultsonglist

import androidx.lifecycle.LiveData
import com.gbros.tabslite.LoadingState
import com.gbros.tabslite.data.tab.SongSearchResult
import com.gbros.tabslite.data.tab.TabType

interface ISearchViewState {
    /**
     * The search query being searched
     */
    val query: String

    /**
     * The songs found so far, each with how many versions of each type it has
     */
    val results: LiveData<List<SongSearchResult>>

    /**
     * Which kinds of tab the results include, or null if this search doesn't let the user choose
     * (and the type filter isn't shown)
     */
    val selectedTypes: LiveData<Set<TabType>?>

    /**
     * The current state of this search. Will be [LoadingState.Loading] if more search results are
     * being fetched, [LoadingState.Success] if the load process is complete
     */
    val searchState: LiveData<LoadingState>

    /**
     * Whether the complete set of search results has already been loaded. Used to disable trying to
     * load more search results
     */
    val allResultsLoaded: LiveData<Boolean>
}
