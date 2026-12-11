package com.gbros.tabslite.data.proxy

import com.gbros.tabslite.data.SearchSuggestions
import com.gbros.tabslite.data.chord.ChordTuning
import com.gbros.tabslite.data.chord.ChordVariation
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
import com.gbros.tabslite.utilities.ErrorReports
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
        // sorted, so the same tabs are the same request, which tabslite.com's CDN can answer from its cache
        // a blank id can't be a tab, and the server refuses a request with one
        val documents = tabIds.filter { it.isNotBlank() }.distinct().sorted().chunked(TabsLiteApi.MAX_TABS_PER_REQUEST).flatMap { chunk ->
            try {
                api.tabs(chunk)
            } catch (ex: NoInternetException) {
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
        return documents.mapNotNull { fields ->
            val id = fields["id"] as? String ?: "?"
            try {
                TabRequestTypeFields.tab(fields).toTab().takeIf { it.content.isNotBlank() }
                    ?: null.also { AppLog.w(TAG, "Fetched tab $id has blank content. Skipping.") }
            } catch (ex: Exception) {
                ErrorReports.unexpected(TAG, "Error processing a tab document ($id) $what", ex, "tab.parse", mapOf("tab_id" to id))
                null
            }
        }
    }

    //#endregion

    //#region songs

    override suspend fun fetchSongDetails(songId: String): SongRequestType? {
        if (songId.isBlank()) return null
        val fields = api.song(songId) ?: return null
        return SongRequestType(
            song_id = fields.string("song_id"),
            song_name = fields.string("song_name"),
            artist_name = fields.string("artist_name"),
            artist_id = fields.string("artist_id"),
            song_genre = fields.string("song_genre"),
            total_votes = (fields["total_votes"] as? Number)?.toInt() ?: 0,
            versions_count = (fields["versions_count"] as? Number)?.toInt() ?: 0,
            status = fields["status"] as? String ?: "pending",
            created_by = fields.string("created_by"),
        )
    }

    //#endregion

    //#region chords

    override suspend fun fetchChordVariations(chordIds: List<CharSequence>, tuning: ChordTuning, tabId: String?): Map<String, List<ChordVariation>> {
        // piano chords are generated locally (PianoChord), so they have no Firestore id
        val instrumentId = tuning.instrument.firestoreId
        if (chordIds.isEmpty() || instrumentId == null) return emptyMap()

        val (names, unrequestable) = chordIds.map { it.toString() }.distinct().partition(::isRequestableChordName)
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

        val result = mutableMapOf<String, List<ChordVariation>>()
        for (fields in documents) {
            val id = fields["chord"] as? String ?: "?"
            try {
                val chord = TabRequestTypeFields.chord(fields)
                result[chord.chord] = chord.variations.map { variation -> variation.toChordVariation(chord.chord, tuning) }
            } catch (ex: Exception) {
                AppLog.e(TAG, "Failed to fetch chord variation for '$id'.", ex)
                ChordFetchReports.unreadable(id, tuning, tabId, ex)
            }
        }

        // the server has no shapes for these chords in this tuning; they're fetched again next time
        val notFound = fetched.filter { it !in result }
        if (notFound.isNotEmpty()) {
            AppLog.w(TAG, "No chord variations for $notFound on ${tuning.instrument} in ${tuning.notes} (tab $tabId)")
            notFound.forEach { ChordFetchReports.notFound(it, tuning, tabId) }
        }
        return result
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

    override suspend fun rateTab(tabId: String, stars: Int): RatingResult = throw AccountsUnavailableException()

    override suspend fun saveMyNote(tabId: String, text: String): Unit = throw AccountsUnavailableException()

    override suspend fun submitTabEdit(edit: TabEditRequestType): Unit = throw AccountsUnavailableException()

    override suspend fun createTabInvite(tabId: String, secret: String, invite: SharingRules.Invite): Unit = throw AccountsUnavailableException()

    override suspend fun fetchTabInvite(tabId: String, secret: String): SharingRules.Invite? = throw AccountsUnavailableException()

    override suspend fun joinTab(tabId: String, uid: String, access: Map<String, Any>): Unit = throw AccountsUnavailableException()

    override suspend fun removeTabReader(tabId: String, uid: String): Unit = throw AccountsUnavailableException()

    override suspend fun fetchTabAccess(tabId: String): List<SharingRules.Access> = throw AccountsUnavailableException()

    override suspend fun fetchTabAccess(tabId: String, uid: String): SharingRules.Access? = throw AccountsUnavailableException()

    override suspend fun shareTabVia(tabId: String, playlistId: String): Unit = throw AccountsUnavailableException()

    //#endregion

    private fun Map<String, Any?>.string(name: String): String = this[name] as? String ?: ""

    /**
     * Whether [name] can be sent in a chords request: the server splits the names on commas and
     * trims them, and refuses the whole request if one is empty
     */
    private fun isRequestableChordName(name: String): Boolean = name.isNotBlank() && ',' !in name && name.trim() == name
}
