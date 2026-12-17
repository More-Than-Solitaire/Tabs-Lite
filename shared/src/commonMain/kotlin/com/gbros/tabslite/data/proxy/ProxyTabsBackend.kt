package com.gbros.tabslite.data.proxy

import com.gbros.tabslite.data.SearchSuggestions
import com.gbros.tabslite.data.chord.ChordTuning
import com.gbros.tabslite.data.chord.ChordVariation
import com.gbros.tabslite.data.firebase.FirestoreDocument
import com.gbros.tabslite.data.servertypes.FetchedDocuments
import com.gbros.tabslite.data.servertypes.SearchRequestType
import com.gbros.tabslite.data.servertypes.SongRequestType
import com.gbros.tabslite.data.servertypes.TabEditRequestType
import com.gbros.tabslite.data.servertypes.TabRequestType
import com.gbros.tabslite.data.servertypes.TabRequestTypeFields
import com.gbros.tabslite.data.sync.SharingRules
import com.gbros.tabslite.data.tab.Tab
import com.gbros.tabslite.data.tab.TabType
import com.gbros.tabslite.data.AccountsUnavailableException
import com.gbros.tabslite.utilities.AppLog
import com.gbros.tabslite.utilities.ChordFetchReports
import com.gbros.tabslite.utilities.NotFoundException
import com.gbros.tabslite.utilities.OwnTabStatus
import com.gbros.tabslite.utilities.RatingResult
import com.gbros.tabslite.utilities.TAG
import com.gbros.tabslite.utilities.TabsBackend
import com.gbros.tabslite.utilities.TabsBackend.NoInternetException
import com.gbros.tabslite.utilities.TabsBackend.TabFetchException
import com.gbros.tabslite.utilities.UltimateGuitarApi
import kotlin.coroutines.cancellation.CancellationException

/**
 * [TabsBackend] for the FOSS edition, which has no Firebase SDK and no accounts: it reads what a
 * signed-out reader may read from Firestore (public tabs, songs and chord shapes) through
 * tabslite.com's read-only API ([TabsLiteApi]), and gets search, suggestions and Popular from
 * ultimate-guitar.com through [UltimateGuitarApi], as the full edition does.
 *
 * Each method reads and parses like the signed-out path of [com.gbros.tabslite.data.firebase.BridgedTabsBackend]
 * (keep the two in step). Nobody is ever signed in, so the user's own rating and note are always
 * null, and anything that needs an account throws [AccountsUnavailableException].
 */
class ProxyTabsBackend internal constructor(private val api: TabsLiteApi) : TabsBackend {
    constructor() : this(TabsLiteApi())

    //#region ultimate-guitar.com

    override suspend fun searchSuggest(query: String): SearchSuggestions? = UltimateGuitarApi.searchSuggest(query)

    override suspend fun search(title: String, artistId: String?, page: Int, types: Set<TabType>): SearchRequestType =
        UltimateGuitarApi.search(title, artistId, page, types)

    override suspend fun fetchTopTabs(): List<Tab> = UltimateGuitarApi.fetchTopTabs()

    //#endregion

    //#region tabs

    override suspend fun fetchTabs(tabIds: List<String>): List<Tab> {
        AppLog.v(TAG, "Loading tabs ${tabIds.joinToString()} from tabslite.com.")
        // A blank id can't be a tab, and the server refuses a request with one. Sorted before
        // chunking, so the same tabs make the same requests, which tabslite.com's CDN can answer
        // from its cache.
        val documents = tabIds.filter { it.isNotBlank() }.distinct().sorted().chunked(TabsLiteApi.MAX_TABS_PER_REQUEST).flatMap { chunk ->
            try {
                api.tabs(chunk)
            } catch (ex: NoInternetException) {
                // name the tabs, which the API's own message doesn't
                throw NoInternetException("Can't fetch tabs (${chunk.joinToString()}). No internet access.", ex)
            }
        }
        if (documents.isEmpty()) throw NotFoundException("Tabs (${tabIds.joinToString()}) not found in database")
        try {
            return documents.map { fields -> TabRequestTypeFields.tab(fields).toTab() }
        } catch (ex: CancellationException) {
            throw ex
        } catch (ex: Exception) {
            throw TabFetchException("Error parsing tabs from tabslite.com", ex)
        }
    }

    override suspend fun fetchTabsBySongId(songId: String): List<Tab> =
        fetchTabsWithContent("for songId $songId") { api.songTabs(songId) }

    override suspend fun fetchTabsBySongName(songName: String, allowPending: Boolean): List<Tab> =
        fetchTabsWithContent("by song name") { api.tabsBySongName(songName, allowPending) }

    /**
     * The tabs [request] returns that can be read and have content
     */
    private suspend fun fetchTabsWithContent(what: String, request: suspend () -> List<Map<String, Any?>>): List<Tab> {
        val documents = try {
            request()
        } catch (ex: CancellationException) {
            throw ex
        } catch (ex: Exception) {
            throw TabFetchException("Error fetching tabs $what from tabslite.com.", ex)
        }
        return FetchedDocuments.tabsWithContent(documents.map { fields -> FirestoreDocument(fields["id"] as? String ?: "?", fields) }, what, TAG)
    }

    //#endregion

    //#region songs

    override suspend fun fetchSongDetails(songId: String): SongRequestType? {
        if (songId.isBlank()) return null
        return api.song(songId)?.let(FetchedDocuments::song)
    }

    //#endregion

    //#region chords

    override suspend fun fetchChordVariations(chordIds: List<String>, tuning: ChordTuning, tabId: String?): Map<String, List<ChordVariation>> {
        // piano chords are generated locally (PianoChord), so they have no Firestore id
        val instrumentId = tuning.instrument.firestoreId
        if (chordIds.isEmpty() || instrumentId == null) return emptyMap()

        val (names, unrequestable) = chordIds.distinct().partition(::isRequestableChordName)
        // chords whose request succeeded, found or not. Names the server can't be asked for can't
        // match a chord, so they count as asked for and not found, as a Firestore query would find
        // nothing for them
        val fetched = unrequestable.toMutableSet()
        val documents = names.sorted().chunked(TabsLiteApi.MAX_CHORDS_PER_REQUEST).flatMap { chunk ->
            try {
                api.chords(instrumentId, tuning.notes, chunk).also { fetched += chunk }
            } catch (ex: CancellationException) {
                throw ex
            } catch (ex: Exception) {
                AppLog.w(TAG, "Failed to fetch chord variations for $chunk.", ex)
                ChordFetchReports.queryFailed(chunk, tuning, tabId, ex)
                emptyList()
            }
        }

        return FetchedDocuments.chordVariations(documents.map { fields -> FirestoreDocument(fields["chord"] as? String ?: "?", fields) }, fetched, tuning, tabId, TAG)
    }

    //#endregion

    //#region the user's own data: there's never a signed-in user

    override suspend fun fetchMyRating(tabId: String): Int? = null

    override suspend fun fetchMyNote(tabId: String): String? = null

    override suspend fun fetchMyTabEdit(tabId: String): TabEditRequestType? = null

    override suspend fun createSong(song: SongRequestType): String = throw AccountsUnavailableException()

    override suspend fun fetchArtistId(artistName: String): String = throw AccountsUnavailableException()

    override suspend fun createArtist(artistName: String): String = throw AccountsUnavailableException()

    override suspend fun createTab(tab: TabRequestType, isPrivate: Boolean): Tab = throw AccountsUnavailableException()

    override suspend fun updateOwnTab(update: TabEditRequestType): Unit = throw AccountsUnavailableException()

    override suspend fun setOwnTabStatus(tabId: String, status: OwnTabStatus): Unit = throw AccountsUnavailableException()

    override suspend fun deleteOwnTab(tabId: String): Unit = throw AccountsUnavailableException()

    override suspend fun rateTab(tabId: String, stars: Int): RatingResult = throw AccountsUnavailableException()

    override suspend fun saveMyNote(tabId: String, text: String): Unit = throw AccountsUnavailableException()

    override suspend fun submitTabEdit(edit: TabEditRequestType): Unit = throw AccountsUnavailableException()

    override suspend fun createTabInvite(tabId: String, secret: String, invite: SharingRules.Invite): Unit = throw AccountsUnavailableException()

    override suspend fun fetchTabInvite(tabId: String, secret: String): SharingRules.Invite? = throw AccountsUnavailableException()

    override suspend fun hasLiveTabInvites(tabId: String, nowMs: Long): Boolean = throw AccountsUnavailableException()

    override suspend fun cancelTabInvites(tabId: String, nowMs: Long): Unit = throw AccountsUnavailableException()

    override suspend fun cancelTabInvitesBy(tabId: String, uid: String): Unit = throw AccountsUnavailableException()

    override suspend fun joinTab(tabId: String, uid: String, access: Map<String, Any>): Unit = throw AccountsUnavailableException()

    override suspend fun removeTabReader(tabId: String, uid: String): Unit = throw AccountsUnavailableException()

    override suspend fun fetchTabAccess(tabId: String): List<SharingRules.Access> = throw AccountsUnavailableException()

    override suspend fun fetchTabAccess(tabId: String, uid: String): SharingRules.Access? = throw AccountsUnavailableException()

    override suspend fun shareTabVia(tabId: String, playlistId: String): Unit = throw AccountsUnavailableException()

    //#endregion


    /**
     * Whether [name] can be sent in a chords request: the server splits the names on commas and
     * trims them, and refuses the whole request if one is empty
     */
    private fun isRequestableChordName(name: String): Boolean = name.isNotBlank() && ',' !in name && name.trim() == name
}
