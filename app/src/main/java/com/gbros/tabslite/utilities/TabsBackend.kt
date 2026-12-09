package com.gbros.tabslite.utilities

import android.content.res.Resources.NotFoundException
import com.gbros.tabslite.data.SearchSuggestions
import com.gbros.tabslite.data.chord.ChordVariation
import com.gbros.tabslite.data.chord.ChordTuning
import com.gbros.tabslite.data.servertypes.SearchRequestType
import com.gbros.tabslite.data.servertypes.SongRequestType
import com.gbros.tabslite.data.servertypes.TabEditRequestType
import com.gbros.tabslite.data.servertypes.TabRequestType
import com.gbros.tabslite.data.tab.Tab
import com.gbros.tabslite.data.tab.TabType

/**
 * A tab's shared rating after the user rated it
 *
 * @param [rating] The tab's new average rating (0-5)
 * @param [votes] How many users have rated the tab
 * @param [stars] The stars saved for the user
 */
data class RatingResult(val rating: Double, val votes: Int, val stars: Int)

/**
 * Everything the app fetches from or sends to the network. [BackendConnection] is the real
 * implementation; tests use an in-memory fake.
 *
 * Methods only fetch or send: none of them write to the local database. Callers decide what to
 * store.
 */
interface TabsBackend {
    /**
     * Search for tabs whose title matches [title].
     *
     * @param [artistId] (Optional) only return songs by this artist. Can be paired with an empty
     * [title] to list an artist's songs.
     * @param [page] The 1-indexed page of results to fetch
     * @param [types] Only return tabs of these types. Must not be empty.
     *
     * @return The results on that page, an empty [SearchRequestType] past the last page, or a
     * [SearchRequestType] with only [SearchRequestType.didYouMean] set when there are no results
     * but there's a suggested query
     */
    suspend fun search(title: String, artistId: String? = null, page: Int, types: Set<TabType> = TabType.DEFAULT_SEARCH_TYPES): SearchRequestType

    /**
     * Fetch search suggestions for [query].
     *
     * @return The suggestions, keyed by the (possibly shortened) query they were fetched for, or
     * null if there are none
     */
    suspend fun searchSuggest(query: String): SearchSuggestions?

    /**
     * Download the passed tabs (at most [MAX_TABS_PER_FETCH]). Tabs taken down for legal reasons
     * ([Tab.isTakenDown]) come back with blank content.
     *
     * @throws NotFoundException if none of the tabs exist
     */
    suspend fun fetchTabs(tabIds: List<String>): List<Tab>

    /**
     * Download one tab.
     *
     * @throws NotFoundException if the tab doesn't exist
     */
    suspend fun fetchTab(tabId: String): Tab = fetchTabs(listOf(tabId)).first()

    /**
     * Today's most popular tabs, most popular first
     */
    suspend fun fetchTopTabs(): List<Tab>

    /**
     * All approved tabs of the song with [songId] that have content, of every type, including
     * user-created ones, and the ones taken down for legal reasons (with blank content)
     */
    suspend fun fetchTabsBySongId(songId: String): List<Tab>

    /**
     * Tabs whose song is named exactly [songName]
     *
     * @param [allowPending] also return tabs that haven't been approved yet
     */
    suspend fun fetchTabsBySongName(songName: String, allowPending: Boolean = false): List<Tab>

    /**
     * Fingerings for each of [chordIds] in [tuning].
     *
     * @return Map from chord name to its fingerings. Chords that couldn't be fetched are left out.
     */
    suspend fun fetchChordVariations(chordIds: List<CharSequence>, tuning: ChordTuning): Map<String, List<ChordVariation>>

    /**
     * Create a new song, or find the existing one with the same name, artist and genre. Songs,
     * artists and tabs are submitted as the signed in user.
     *
     * @throws IllegalStateException if nobody is signed in
     * @return The song's ID
     */
    suspend fun createSong(song: SongRequestType): String

    /**
     * @return The song with [songId], or null if there isn't one
     */
    suspend fun fetchSongDetails(songId: String): SongRequestType?

    /**
     * Create a new tab. The song details (name, artist, genre) are filled in from the tab's song.
     *
     * @return The created tab
     */
    suspend fun createTab(tab: TabRequestType): Tab

    /**
     * @return The ID of the artist named [artistName]
     *
     * @throws NotFoundException if there's no artist with that name
     */
    suspend fun fetchArtistId(artistName: String): String

    /**
     * Create a new artist named [artistName].
     *
     * @return The new artist's ID
     */
    suspend fun createArtist(artistName: String): String

    /**
     * Rate the tab with [tabId] [stars] (1-5) as the signed in user, replacing their earlier rating
     * of it if they have one. The server folds it into the tab's shared rating.
     *
     * @return The tab's new rating and vote count, and the stars saved for the user
     */
    suspend fun rateTab(tabId: String, stars: Int): RatingResult

    /**
     * @return How many stars the signed in user rated the tab with [tabId], or null if they haven't
     * rated it or nobody is signed in
     */
    suspend fun fetchMyRating(tabId: String): Int?

    /**
     * @return The signed in user's private note on the tab with [tabId], or null if they haven't
     * written one or nobody is signed in
     */
    suspend fun fetchMyNote(tabId: String): String?

    /**
     * Save [text] as the signed in user's private note on the tab with [tabId], replacing their
     * earlier note. A blank [text] deletes the note.
     */
    suspend fun saveMyNote(tabId: String, text: String)

    /**
     * Submit [edit] as the signed in user's suggested fix to its tab, replacing their earlier
     * suggestion for that tab if it's still waiting for review.
     *
     * @throws IllegalStateException if nobody is signed in
     */
    suspend fun submitTabEdit(edit: TabEditRequestType)

    /**
     * @return The signed in user's suggested fix to the tab with [tabId] that's waiting for review,
     * or null if there isn't one or nobody is signed in
     */
    suspend fun fetchMyTabEdit(tabId: String): TabEditRequestType?

    //#region errors

    /**
     * The device isn't connected to the internet (or the server couldn't be reached)
     */
    class NoInternetException : Exception {
        constructor() : super()
        constructor(message: String) : super(message)
        constructor(message: String, cause: Throwable) : super(message, cause)
        constructor(cause: Throwable) : super(cause)
    }

    class SearchException(message: String, cause: Throwable) : Exception(message, cause)

    open class TabFetchException : Exception {
        constructor(message: String) : super(message)
        constructor(message: String, cause: Throwable) : super(message, cause)
    }

    /**
     * The server won't return this content for legal reasons (HTTP 451)
     */
    class UnavailableForLegalReasonsException(message: String) : NotFoundException(message)

    //#endregion

    companion object {
        /**
         * The most tabs [fetchTabs] takes at once. Firestore allows at most 30 disjunctions, and the
         * query filters on 3 statuses (approved, pending, taken down), so each tab counts 3 times.
         */
        const val MAX_TABS_PER_FETCH = 10
    }
}
