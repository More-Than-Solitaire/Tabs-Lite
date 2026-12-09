package com.gbros.tabslite.data

import android.util.Log
import com.gbros.tabslite.data.chord.ChordVariation
import com.gbros.tabslite.data.chord.ChordTuning
import com.gbros.tabslite.data.playlist.TabSuggestion
import com.gbros.tabslite.data.servertypes.SongRequestType
import com.gbros.tabslite.data.servertypes.TabEditRequestType
import com.gbros.tabslite.data.servertypes.TabRequestType
import com.gbros.tabslite.data.tab.Tab
import com.gbros.tabslite.data.tab.TabSettings
import com.gbros.tabslite.data.tab.TabType
import com.gbros.tabslite.utilities.RatingResult
import com.gbros.tabslite.utilities.ErrorReports
import com.gbros.tabslite.utilities.TAG
import com.gbros.tabslite.utilities.TabsBackend
import com.gbros.tabslite.utilities.UsageMetrics
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map

/**
 * Tabs, songs, search and chord shapes: what's stored, and fetching what isn't. Everything fetched
 * is stored in the database, and screens show it from there.
 */
class TabRepository(private val dataAccess: DataAccess, private val backend: TabsBackend) {

    //#region tabs

    /**
     * Make sure the full tab (not just the part shown in search results) is stored, downloading it
     * if its content hasn't been downloaded yet, or if [forceDownload]. A tab that was taken down
     * keeps the content already downloaded to this device.
     *
     * @return the stored tab
     */
    suspend fun load(tabId: String, forceDownload: Boolean = false): Tab {
        return if (forceDownload || !dataAccess.existsWithContent(tabId)) {
            Log.d(TAG, "Fetching tab $tabId from internet (force = $forceDownload)")
            withSavedContent(backend.fetchTab(tabId)).also { dataAccess.upsert(it) }
        } else {
            dataAccess.getTabInstance(tabId)
        }
    }

    /**
     * [tab] as fetched, but if it was taken down (so it was fetched without content), with the
     * content already downloaded to this device, if any
     */
    private suspend fun withSavedContent(tab: Tab): Tab {
        if (!tab.isTakenDown() || tab.content.isNotBlank()) return tab
        val saved = dataAccess.getContent(tab.tabId)
        return if (saved.isNullOrBlank()) tab else tab.copy(content = saved)
    }

    /**
     * How many open screens show each tab, so [clearUnusedContent] keeps their content
     */
    private val openTabCounts = mutableMapOf<String, Int>()

    /**
     * Keep the content of the tab with [tabId] while a screen shows it, until [releaseContent]
     */
    fun holdContent(tabId: String) = synchronized(openTabCounts) {
        openTabCounts[tabId] = (openTabCounts[tabId] ?: 0) + 1
    }

    /**
     * Undo one [holdContent]
     */
    fun releaseContent(tabId: String) = synchronized(openTabCounts) {
        val count = openTabCounts[tabId] ?: return@synchronized
        if (count <= 1) openTabCounts.remove(tabId) else openTabCounts[tabId] = count - 1
    }

    /**
     * Forget the downloaded content of the tabs that aren't in a playlist (Favorites and Popular
     * included) or open, to free space. They're downloaded again when next opened.
     *
     * @return how many tabs' content was forgotten
     */
    suspend fun clearUnusedContent(): Int {
        val open = synchronized(openTabCounts) { openTabCounts.keys.toList() }
        return dataAccess.clearContentOfTabsNotInPlaylists(open)
    }

    /**
     * Every stored version of a song
     */
    fun observeVersions(songId: String): Flow<List<Tab>> = dataAccess.getTabsBySongId(songId)

    /**
     * Store every version of a song, including ones other users created, which search doesn't return
     */
    suspend fun refreshVersions(songId: String) {
        dataAccess.upsertAll(backend.fetchTabsBySongId(songId).map { withSavedContent(it) })
    }

    /**
     * Store every version of [tab]'s song if no other version of its type is stored, or if [force].
     * A tab opened without searching first (from a playlist, a link or Popular) may have none of its
     * other versions stored. [Tab.versionsCount] can't tell whether some are missing: search sets it
     * from one page of results, and Firestore's copy is often stale.
     */
    suspend fun refreshVersionsIfMissing(tab: Tab, force: Boolean = false) {
        if (tab.songId.isBlank()) return
        if (!force) {
            val othersStored = observeVersions(tab.songId).first().any { it.type == tab.type && it.tabId != tab.tabId }
            if (othersStored) return
        }
        refreshVersions(tab.songId)
    }

    /**
     * The stored tabs whose song is named exactly [songName], only approved ones unless [allowPending]
     */
    fun observeExactMatches(songName: String, allowPending: Boolean): Flow<List<Tab>> = dataAccess.getTabsBySongName(songName, allowPending)

    /**
     * Store the tabs whose song is named exactly [songName]
     */
    suspend fun refreshExactMatches(songName: String, allowPending: Boolean) {
        dataAccess.upsertAll(backend.fetchTabsBySongName(songName, allowPending))
    }

    //#endregion

    //#region ratings

    /**
     * Rate [tab] [stars] (1-5) as the signed in user, replacing their earlier rating of it, and
     * store the tab's new shared rating and vote count
     *
     * @return The tab's new rating and vote count, and the user's stars
     */
    suspend fun rateTab(tab: Tab, stars: Int): RatingResult {
        val result = backend.rateTab(tab.tabId, stars)
        dataAccess.upsert(tab.copy(rating = result.rating, votes = result.votes))
        return result
    }

    /**
     * How many stars the signed in user rated the tab with [tabId], or null if they haven't rated it
     * or nobody is signed in
     */
    suspend fun myRating(tabId: String): Int? = backend.fetchMyRating(tabId)

    //#endregion

    //#region notes

    /**
     * The signed in user's private note on the tab with [tabId], or null if they haven't written one
     * or nobody is signed in
     */
    suspend fun myNote(tabId: String): String? = backend.fetchMyNote(tabId)

    /**
     * Save [text] as the signed in user's private note on the tab with [tabId]. It's trimmed and
     * capped at [MAX_NOTE_LENGTH] characters, and a blank note deletes it.
     *
     * @return The note as saved, or null if it was deleted
     */
    suspend fun saveNote(tabId: String, text: String): String? {
        val note = normalizeNote(text)
        backend.saveMyNote(tabId, note ?: "")
        return note
    }

    //#endregion

    //#region per-tab settings

    /**
     * The zoom level and autoscroll speed saved for the tab with [tabId], or null if neither was saved
     */
    suspend fun tabSettings(tabId: String): TabSettings? = dataAccess.getTabSettings(tabId)

    suspend fun saveFontSize(tabId: String, fontSizeSp: Float) = dataAccess.setTabFontSize(tabId, fontSizeSp)

    suspend fun saveAutoscrollPosition(tabId: String, sliderPosition: Float) = dataAccess.setTabAutoscrollPosition(tabId, sliderPosition)

    //#endregion

    //#region search

    /**
     * Start a search for [query] that returns tabs of [types], optionally only songs by [artistId]
     * (pass an empty [query] to list an artist's songs). Get the results a page at a time with
     * [Search.nextPage].
     */
    fun search(query: String, artistId: String?, types: Set<TabType> = TabType.DEFAULT_SEARCH_TYPES) = Search(query, artistId, types)

    /**
     * One search, a page at a time. Each page's tabs are stored (without their content), so the
     * song's versions can be shown without downloading each one.
     */
    inner class Search internal constructor(private var query: String, private val artistId: String?, private val types: Set<TabType>) {
        /**
         * The most recently fetched page
         */
        private var currentPage = 0

        /**
         * The next page of results. When there are no results but a "did you mean" query, searches
         * for that instead.
         *
         * @return every tab on the next page, in ranked order (group them with
         * [com.gbros.tabslite.data.tab.SongSearchResult.groupBySong]), or an empty list once there
         * are no more results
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
            ErrorReports.problem(TAG, "Empty search result fallback after 3 Did You Mean tries. Shouldn't happen normally.", "search.did_you_mean_loop")
            return listOf()
        }

        /**
         * @throws DidYouMeanException if there are no results, but there's a suggested query
         */
        private suspend fun fetchPage(page: Int): List<Tab> {
            Log.d(TAG, "starting search page $page artist $artistId")
            val hasQuery = query.isNotBlank()
            val hasArtistFilter = !artistId.isNullOrBlank() && artistId != "0"
            val searchResult = try {
                backend.search(query, artistId, page, types)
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
                searchResult.getTabsInOrder()
            }
        }
    }

    private class DidYouMeanException(val didYouMean: String) : Exception()

    //#endregion

    //#region suggestions

    /**
     * Up to 7 downloaded songs matching [query], with the playlist entry each is in, if any
     */
    fun tabSuggestions(query: String): Flow<List<TabSuggestion>> = dataAccess.findMatchingSongs(query)

    /**
     * The stored search suggestions for [query]. Fetch them with [refreshSearchSuggestions].
     */
    fun searchSuggestions(query: String): Flow<List<String>> =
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
     * The stored shapes of [chord] in [tuning]
     */
    fun observeChordVariations(chord: String, tuning: ChordTuning): Flow<List<ChordVariation>> =
        dataAccess.observeChordVariations(chord, tuning.instrument, tuning.notes)

    /**
     * One stored shape for each of [chords] that has any, in [tuning]
     */
    fun observeFirstChordVariations(chords: List<String>, tuning: ChordTuning): Flow<List<ChordVariation>> =
        dataAccess.observeFirstChordVariations(chords, tuning.instrument, tuning.notes)

    /**
     * Make sure the shapes for each of [chords] are stored for [tuning], downloading the ones that
     * aren't
     */
    suspend fun downloadChords(chords: List<String>, tuning: ChordTuning) {
        val alreadyDownloaded = dataAccess.findAll(chords, tuning.instrument, tuning.notes)
        val missing = chords.filter { it !in alreadyDownloaded }
        if (missing.isNotEmpty()) {
            dataAccess.insertAll(backend.fetchChordVariations(missing, tuning).values.flatten())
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

    /**
     * Submit a suggested fix to a tab for review. Once a moderator approves it, it replaces the tab's content.
     */
    suspend fun submitEdit(edit: TabEditRequestType) = backend.submitTabEdit(edit)

    /**
     * The signed in user's suggested fix to the tab with [tabId] that's still waiting for review, if any
     */
    suspend fun fetchMyEdit(tabId: String): TabEditRequestType? = backend.fetchMyTabEdit(tabId)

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

        /**
         * The longest note the server accepts (firestore.rules in tabslite-backend; web/src/model/note.ts)
         */
        const val MAX_NOTE_LENGTH = 2000

        /**
         * [text] trimmed and capped at [MAX_NOTE_LENGTH], or null if it's blank
         */
        fun normalizeNote(text: String): String? = text.trim().take(MAX_NOTE_LENGTH).trimEnd().ifEmpty { null }
    }
}
