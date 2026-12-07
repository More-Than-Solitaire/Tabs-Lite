package com.gbros.tabslite.viewmodel

import android.util.Log
import androidx.lifecycle.LiveData
import androidx.lifecycle.MutableLiveData
import androidx.lifecycle.switchMap
import com.gbros.tabslite.LoadingState
import com.gbros.tabslite.R
import com.gbros.tabslite.data.TabRepository
import com.gbros.tabslite.data.playlist.TabSuggestion
import com.gbros.tabslite.utilities.TAG
import com.gbros.tabslite.utilities.TabsBackend
import com.gbros.tabslite.view.tabsearchbar.ITabSearchBarViewState
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch

/**
 * The view model to handle business logic for the [com.gbros.tabslite.view.tabsearchbar.TabsSearchBar]
 * view. Meant to be used as a sub-view underneath another view
 */
class TabSearchBarViewModel(
    /**
     * The initial query value to use
     */
    initialQuery: String = "",

    /**
     * Where suggestions come from
     */
    private val tabs: TabRepository,

    /**
     * Where suggestions are fetched: the owning screen's scope, so fetches stop when it closes
     */
    private val scope: CoroutineScope,
) : ITabSearchBarViewState {

    //#region view state

    /**
     * The current query to be displayed in the search bar
     */
    override val query: MutableLiveData<String> = MutableLiveData(initialQuery)

    /**
     * A couple suggested tabs already loaded in the database
     */
    override val tabSuggestions: LiveData<List<TabSuggestion>> = query.switchMap { currentQuery ->
        tabs.tabSuggestions(currentQuery)
    }

    /**
     * The current search suggestions to be displayed
     */
    override val searchSuggestions: LiveData<List<String>> = query.switchMap { currentQuery ->
        tabs.searchSuggestions(currentQuery)
    }

    override val loadingState: MutableLiveData<LoadingState> = MutableLiveData(LoadingState.Success)

    //#endregion

    //#region public methods

    /**
     * To be called when the query changes. Updates the query display, and launches a fetch for the
     * most recent search suggestions for that query
     */
    fun onQueryChange(newQuery: String) {
        query.value = newQuery

        scope.launch {
            try {
                tabs.refreshSearchSuggestions(newQuery)
            } catch (ex: TabsBackend.NoInternetException) {
                // no internet access to fetch search results.
                loadingState.postValue(LoadingState.Error(R.string.message_search_suggestion_no_internet))
                Log.i(TAG, "No internet connection: ${ex.message}", ex)
            } catch (ex: CancellationException) {
                throw ex
            } catch (ex: Exception) {
                loadingState.postValue(LoadingState.Error(R.string.message_search_suggestion_unexpected_error))
            }
        }
    }

    //#endregion

    //#region init

    init {
        onQueryChange(initialQuery)  // preload search suggestions for initial query
    }

    //#endregion
}