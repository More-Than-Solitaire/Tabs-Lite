package com.gbros.tabslite.data.proxy

import com.gbros.tabslite.data.filter.SearchScope
import com.gbros.tabslite.data.SearchSuggestions
import com.gbros.tabslite.data.TabRepository
import com.gbros.tabslite.data.servertypes.SearchRequestType
import com.gbros.tabslite.data.tab.Tab
import com.gbros.tabslite.data.tab.TabType
import com.gbros.tabslite.utilities.AppLog
import com.gbros.tabslite.utilities.NotFoundException
import com.gbros.tabslite.utilities.TAG
import com.gbros.tabslite.utilities.TabsBackend
import com.gbros.tabslite.utilities.TabsBackend.NoInternetException
import com.gbros.tabslite.utilities.TabsBackend.SearchException
import com.gbros.tabslite.utilities.UsageMetrics
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.IO
import kotlinx.coroutines.withContext
import kotlin.coroutines.cancellation.CancellationException

/** Search, search suggestions and Popular from tabslite.com, as both editions' [TabsBackend] answer them */
internal class TabsLiteSearch(
    private val api: TabsLiteApi,
    /** Where answers are read; off the main thread, since screens call these from their scope */
    private val ioDispatcher: CoroutineDispatcher = Dispatchers.IO,
) {
    /** As [TabsBackend.search]: throws [NoInternetException] when offline, [SearchException] for other failures */
    suspend fun search(title: String, artistId: String?, page: Int, types: Set<TabType>): SearchRequestType {
        // "0" was ultimate-guitar.com's "any artist"
        val artist = artistId?.takeIf { it.isNotBlank() && it != "0" }
        return try {
            withContext(ioDispatcher) { api.search(title, page, types, artist) }.also { AppLog.v(TAG, "Search page $page success.") }
        } catch (_: NotFoundException) {
            SearchRequestType()
        } catch (ex: CancellationException) {
            throw ex
        } catch (ex: NoInternetException) {
            throw ex
        } catch (ex: Exception) {
            AppLog.w(TAG, "Couldn't fetch search results for page $page", ex)
            throw SearchException("Couldn't fetch search results for page $page", ex)
        }
    }

    /** As [TabsBackend.searchSuggest], keyed by [TabRepository.suggestionKey] of [query]; null for a blank query */
    suspend fun searchSuggest(query: String, scope: SearchScope? = null): SearchSuggestions? {
        val key = TabRepository.suggestionKey(query)
        if (key.isBlank()) return null
        return try {
            val suggestions = withContext(ioDispatcher) { api.suggest(key, scope) }
            UsageMetrics.searchSuggestionsRequested(
                query.length,
                if (suggestions.isNotEmpty()) UsageMetrics.SearchOutcome.RESULTS else UsageMetrics.SearchOutcome.NO_RESULTS,
            )
            // stored even when empty, so the search bar knows the answer came and stops showing older ones
            SearchSuggestions(query = key, suggestions)
        } catch (ex: CancellationException) {
            throw ex
        } catch (ex: NoInternetException) {
            throw ex
        } catch (ex: Exception) {
            UsageMetrics.searchSuggestionsRequested(query.length, UsageMetrics.SearchOutcome.ERROR)
            AppLog.w(TAG, "Couldn't fetch search suggestions", ex)
            throw SearchException("Couldn't fetch search suggestions", ex)
        }
    }

    /** As [TabsBackend.fetchTopTabs] */
    suspend fun fetchTopTabs(page: Int): SearchRequestType = withContext(ioDispatcher) { api.top(TabType.DEFAULT_SEARCH_TYPES, page) }

    /** As [TabsBackend.fetchNewlyAddedTabs] */
    suspend fun fetchNewlyAddedTabs(page: Int): SearchRequestType = withContext(ioDispatcher) { api.newlyAdded(TabType.DEFAULT_SEARCH_TYPES, page) }
}
