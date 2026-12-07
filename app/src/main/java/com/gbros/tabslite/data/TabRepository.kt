package com.gbros.tabslite.data

import android.content.res.Resources.NotFoundException
import android.util.Log
import androidx.lifecycle.LiveData
import androidx.lifecycle.map
import com.gbros.tabslite.data.chord.Instrument
import com.gbros.tabslite.data.playlist.TabSuggestion
import com.gbros.tabslite.data.servertypes.SongRequestType
import com.gbros.tabslite.data.servertypes.TabRequestType
import com.gbros.tabslite.data.tab.Tab
import com.gbros.tabslite.utilities.TAG
import com.gbros.tabslite.utilities.TabsBackend
import com.gbros.tabslite.utilities.UsageMetrics
import kotlinx.coroutines.flow.Flow

/**
 * Tabs, songs, search and chord shapes: what's stored, and fetching what isn't. Everything fetched
 * is stored in the database, and screens show it from there.
 */
class TabRepository(private val dataAccess: DataAccess, private val backend: TabsBackend) {

    //#region tabs

    /**
     * Make sure the full tab (not just the part shown in search results) is stored, downloading it
     * if its content hasn't been downloaded yet, or if [forceDownload].
     *
     * @return the stored tab
     */
    suspend fun load(tabId: String, forceDownload: Boolean = false): Tab {
        return if (forceDownload || !dataAccess.existsWithContent(tabId)) {
            Log.d(TAG, "Fetching tab $tabId from internet (force = $forceDownload)")
            backend.fetchTab(tabId).also { dataAccess.upsert(it) }
        } else {
            dataAccess.getTabInstance(tabId)
        }
    }

    /**
     * Download the tabs in a playlist (or in every playlist, if [playlistId] is null) whose content
     * hasn't been downloaded yet, one at a time. Stops at the first tab that fails for lack of
     * internet; other failures skip that tab.
     */
    suspend fun downloadMissingPlaylistTabs(playlistId: Int? = null, onProgressChange: (progress: Float) -> Unit = {}) {
        val emptyTabs: List<String> = if (playlistId == null) dataAccess.getEmptyPlaylistTabIds() else dataAccess.getEmptyPlaylistTabIds(playlistId)
        Log.d(TAG, "Found ${emptyTabs.size} empty playlist tabs (filter by playlist id: $playlistId) to fetch")
        var numFetchedTabs = 0f
        emptyTabs.forEach { tabId ->
            try {
                onProgressChange(++numFetchedTabs / emptyTabs.size.toFloat())
                dataAccess.upsert(backend.fetchTab(tabId))
            } catch (ex: TabsBackend.NoInternetException) {
                Log.i(TAG, "Not connected to the internet during empty tab fetch for tab $tabId for playlist $playlistId: ${ex.message}. Skipping the rest of the tabs in this playlist.")
                throw ex  // exit the fetch if we're not connected to the internet
            } catch (ex: TabsBackend.UnavailableForLegalReasonsException) { // must be before catch for NotFoundException since this is a type of NotFoundException
                Log.i(TAG, "Tab $tabId unavailable for legal reasons.")
            } catch (ex: NotFoundException) {
                Log.e(TAG, "Tab NOT FOUND during fetch of empty tab $tabId for playlist $playlistId")
            } catch (ex: Exception) {
                Log.w(TAG, "Fetch of empty tab $tabId for playlist $playlistId failed: ${ex.message}", ex)
            }
        }
        onProgressChange(1f)
        Log.i(TAG, "Done fetching ${emptyTabs.size} empty tabs")
    }

    /**
     * Store every version of a song, including ones other users created, which search doesn't return
     */
    /**
     * Every stored version of a song
     */
    fun observeVersions(songId: String): LiveData<List<Tab>> = dataAccess.getTabsBySongId(songId)

    suspend fun refreshVersions(songId: String) {
        dataAccess.upsertAll(backend.fetchTabsBySongId(songId))
    }

    /**
     * Store the tabs whose song is named exactly [songName]
     */
    /**
     * The stored tabs whose song is named exactly [songName], only approved ones unless [allowPending]
     */
    fun observeExactMatches(songName: String, allowPending: Boolean): Flow<List<Tab>> = dataAccess.getTabsBySongName(songName, allowPending)

    suspend fun refreshExactMatches(songName: String, allowPending: Boolean) {
        dataAccess.upsertAll(backend.fetchTabsBySongName(songName, allowPending))
    }

    //#endregion

    //#region search

    /**
     * Start a search for [query], optionally only songs by [artistId] (pass an empty [query] to list
     * an artist's songs). Get the results a page at a time with [Search.nextPage].
     */
    fun search(query: String, artistId: String?) = Search(query, artistId)

    /**
     * One search, a page at a time. Each page's tabs are stored (without their content), so the
     * song's versions can be shown without downloading each one.
     */
    inner class Search internal constructor(private var query: String, private val artistId: String?) {
        /**
         * The most recently fetched page
         */
        private var currentPage = 0

        /**
         * The next page of results. When there are no results but a "did you mean" query, searches
         * for that instead.
         *
         * @return the next page, or an empty list once there are no more results
         */
        suspend fun nextPage(): List<Tab> {
            var retriesLeft = 3
            while (retriesLeft-- > 0) {
                try {
                    val results = fetchPage(++currentPage)
                    if (results.isEmpty()) {
                        currentPage--
                    }
                    return results
                } catch (ex: DidYouMeanException) {
                    // no results, but a suggested alternate query available; automatically try that
                    currentPage = 0
                    query = ex.didYouMean
                }
            }

            // fallback to empty result list. Normally we shouldn't get here
            Log.e(TAG, "Empty search result fallback after 3 Did You Mean tries. Shouldn't happen normally.")
            return listOf()
        }

        /**
         * @throws DidYouMeanException if there are no results, but there's a suggested query
         */
        private suspend fun fetchPage(page: Int): List<Tab> {
            Log.d(TAG, "starting search '$query' page $page artist $artistId")
            val hasQuery = query.isNotBlank()
            val hasArtistFilter = !artistId.isNullOrBlank() && artistId != "0"
            val searchResult = try {
                backend.search(query, artistId, page)
            } catch (ex: Exception) {
                UsageMetrics.searchPageRequested(page, hasQuery, hasArtistFilter, UsageMetrics.SearchOutcome.ERROR, resultCount = 0)
                throw ex
            }

            return if (!searchResult.didYouMean.isNullOrBlank()) {
                UsageMetrics.searchPageRequested(page, hasQuery, hasArtistFilter, UsageMetrics.SearchOutcome.DID_YOU_MEAN, resultCount = 0)
                throw DidYouMeanException(searchResult.didYouMean!!)
            } else if (searchResult.getSongs().isEmpty()) {
                UsageMetrics.searchPageRequested(page, hasQuery, hasArtistFilter, UsageMetrics.SearchOutcome.NO_RESULTS, resultCount = 0)
                listOf()  // all search results have been fetched
            } else {
                UsageMetrics.searchPageRequested(page, hasQuery, hasArtistFilter, UsageMetrics.SearchOutcome.RESULTS, searchResult.getSongs().size)
                // store every version, so the song's versions can be shown without loading each one
                dataAccess.insertTabsIfMissing(searchResult.getAllTabs())

                Log.d(TAG, "Successful search for $query page $page.  Results: ${searchResult.getSongs().size}")
                searchResult.getSongs()
            }
        }
    }

    private class DidYouMeanException(val didYouMean: String) : Exception()

    //#endregion

    //#region suggestions

    /**
     * Up to 7 downloaded songs matching [query], with the playlist entry each is in, if any
     */
    fun tabSuggestions(query: String): LiveData<List<TabSuggestion>> = dataAccess.findMatchingSongs(query)

    /**
     * The stored search suggestions for [query]. Fetch them with [refreshSearchSuggestions].
     */
    fun searchSuggestions(query: String): LiveData<List<String>> =
        dataAccess.getRawSearchSuggestions(suggestionKey(query)).map { stored -> matchingSuggestions(stored?.suggestedSearches, query) }

    /**
     * Fetch and store the search suggestions for [query]
     */
    suspend fun refreshSearchSuggestions(query: String) {
        backend.searchSuggest(query)?.let { suggestions -> dataAccess.upsert(suggestions) }
    }

    //#endregion

    //#region chords

    /**
     * Make sure the shapes for each of [chords] are stored for [instrument], downloading the ones
     * that aren't. Piano chords are generated, so there's nothing to download for them.
     */
    suspend fun downloadChords(chords: List<String>, instrument: Instrument) {
        if (instrument == Instrument.Piano) return

        val alreadyDownloaded = dataAccess.findAll(chords, instrument)
        val missing = chords.filter { it !in alreadyDownloaded }
        if (missing.isNotEmpty()) {
            fetchChords(missing)
        }
    }

    /**
     * Fetch and store the guitar and ukulele shapes for [chords]
     */
    private suspend fun fetchChords(chords: List<String>) {
        for (instrument in listOf(Instrument.Guitar, Instrument.Ukulele)) {
            dataAccess.insertAll(backend.fetchChordVariations(chords, instrument).values.flatten())
        }
    }

    //#endregion

    //#region creating songs and tabs

    /**
     * Submit a new song for review
     *
     * @return the new song's ID
     */
    suspend fun createSong(song: SongRequestType): String = backend.createSong(song)

    /**
     * The song's name and artist, or null if there's no song with that ID
     */
    suspend fun fetchSongDetails(songId: String): SongRequestType? = backend.fetchSongDetails(songId)

    /**
     * The ID of the artist with this name
     *
     * @throws android.content.res.Resources.NotFoundException if there's no such artist
     */
    suspend fun findArtistId(artistName: String): String = backend.fetchArtistId(artistName)

    /**
     * @return the new artist's ID
     */
    suspend fun createArtist(artistName: String): String = backend.createArtist(artistName)

    /**
     * Submit a new tab for review, and store it
     *
     * @return the stored tab
     */
    suspend fun createTab(tab: TabRequestType): Tab = backend.createTab(tab).also { dataAccess.upsert(it) }

    //#endregion

    companion object {
        /**
         * Suggestions are stored by the first 5 characters of the query; longer queries filter them
         */
        fun suggestionKey(query: String) = query.take(5)

        /**
         * The suggestions stored for a query's [suggestionKey] that still match the whole [query]
         */
        fun matchingSuggestions(stored: List<String>?, query: String): List<String> =
            stored?.filter { suggestion -> suggestion.contains(other = query, ignoreCase = true) } ?: listOf()
    }
}
