package com.gbros.tabslite.utilities

import com.gbros.tabslite.audio.ChordFollowCalibrationReport
import com.gbros.tabslite.audio.ChordFollowSessionReport
import com.gbros.tabslite.data.SearchSuggestions
import com.gbros.tabslite.data.chord.ChordVariation
import com.gbros.tabslite.data.chord.ChordTuning
import com.gbros.tabslite.data.servertypes.SearchRequestType
import com.gbros.tabslite.data.sync.SharingRules
import com.gbros.tabslite.data.servertypes.SongRequestType
import com.gbros.tabslite.data.servertypes.TabEditRequestType
import com.gbros.tabslite.data.servertypes.TabRequestType
import com.gbros.tabslite.data.tab.Tab
import com.gbros.tabslite.data.tab.TabType

/** A tab's shared rating after the user rated it */
data class RatingResult(
    /** The tab's new average rating, 0-5 */
    val rating: Double,
    /** The tab's new number of ratings */
    val votes: Int,
    /** The stars saved for the user */
    val stars: Int,
)

/** The statuses the author of a tab can move it between */
enum class OwnTabStatus(
    /** The tab's `status` value on the server */
    val serverName: String,
) {
    Private(Tab.STATUS_PRIVATE),
    Pending(Tab.STATUS_PENDING),
}

/** Methods only fetch or send: none of them write to the local database. Callers decide what to store. */
interface TabsBackend {
    /**
     * [page] is 1-indexed and [types] must not be empty. Empty past the last page; only
     * [SearchRequestType.didYouMean] is set when there are no results but there's a suggested query.
     */
    suspend fun search(title: String, artistId: String? = null, page: Int, types: Set<TabType> = TabType.DEFAULT_SEARCH_TYPES): SearchRequestType

    /** Keyed by the (possibly shortened) query they were fetched for, or null if there are none */
    suspend fun searchSuggest(query: String): SearchSuggestions?

    /** Tabs the user can't read are left out. Throws [NotFoundException] if none of the tabs exist. */
    suspend fun fetchTabs(tabIds: List<String>): List<Tab>

    /** @throws NotFoundException if the tab doesn't exist */
    suspend fun fetchTab(tabId: String): Tab = fetchTabs(listOf(tabId)).first()

    /** Most popular first */
    suspend fun fetchTopTabs(): List<Tab>

    /** Approved tabs with content only */
    suspend fun fetchTabsBySongId(songId: String): List<Tab>

    /** Tabs with content whose song is named exactly [songName]: approved ones, and pending ones too if [allowPending] */
    suspend fun fetchTabsBySongName(songName: String, allowPending: Boolean = false): List<Tab>

    /**
     * Empty for a chord the server has none of; chords that couldn't be fetched are left out.
     * [tabId] is the tab the chords are on, if any, so reports of failed fetches name it.
     */
    suspend fun fetchChordVariations(chordIds: List<String>, tuning: ChordTuning, tabId: String? = null): Map<String, List<ChordVariation>>

    /**
     * Returns the existing song with the same name, artist and genre if there is one.
     * @throws IllegalStateException if nobody is signed in
     */
    suspend fun createSong(song: SongRequestType): String

    /** The song with [songId], or null if there isn't one or [songId] is blank */
    suspend fun fetchSongDetails(songId: String): SongRequestType?

    /**
     * If the answer never came, sending a tab with the same ID again creates it only if the first one
     * didn't arrive, and otherwise updates it. Throws [IllegalStateException] if nobody is signed in.
     */
    suspend fun createTab(tab: TabRequestType, isPrivate: Boolean): Tab

    /** [TabEditRequestType.summary] isn't used. Throws [IllegalStateException] if nobody is signed in. */
    suspend fun updateOwnTab(update: TabEditRequestType)

    /** @throws IllegalStateException if nobody is signed in */
    suspend fun setOwnTabStatus(tabId: String, status: OwnTabStatus)

    /**
     * Only a private tab can be deleted, not one waiting for review. Throws [IllegalStateException]
     * if nobody is signed in, [AccessDeniedException] if the server refuses.
     */
    suspend fun deleteOwnTab(tabId: String)

    /** @throws NotFoundException if there's no artist with that name */
    suspend fun fetchArtistId(artistName: String): String

    /** Creates an artist named [artistName], waiting for review, and returns its ID */
    suspend fun createArtist(artistName: String): String

    /** [stars] is 1-5; replaces the user's earlier rating of the tab if they have one. */
    suspend fun rateTab(tabId: String, stars: Int): RatingResult

    /** Null if they haven't rated it or nobody is signed in */
    suspend fun fetchMyRating(tabId: String): Int?

    /** Null if they haven't written one or nobody is signed in */
    suspend fun fetchMyNote(tabId: String): String?

    /** A blank [text] deletes the note. */
    suspend fun saveMyNote(tabId: String, text: String)

    /** @throws IllegalStateException if nobody is signed in */
    suspend fun submitTabEdit(edit: TabEditRequestType)

    /** Null if there isn't one or nobody is signed in */
    suspend fun fetchMyTabEdit(tabId: String): TabEditRequestType?

    /** @throws AccessDeniedException if the server refuses */
    suspend fun createTabInvite(tabId: String, secret: String, invite: SharingRules.Invite)

    /** The invite [secret] to the tab [tabId], or null if there's no such invite */
    suspend fun fetchTabInvite(tabId: String, secret: String): SharingRules.Invite?

    /** @throws AccessDeniedException if the server refuses */
    suspend fun joinTab(tabId: String, uid: String, access: Map<String, Any>)

    /** @throws AccessDeniedException if the server refuses */
    suspend fun removeTabReader(tabId: String, uid: String)

    /** @throws AccessDeniedException if the server refuses */
    suspend fun hasLiveTabInvites(tabId: String, nowMs: Long): Boolean

    /** People who joined stay. Throws [AccessDeniedException] if the server refuses. */
    suspend fun cancelTabInvites(tabId: String, nowMs: Long)

    /**
     * So [uid] can't use one to come back once they're removed. Throws [AccessDeniedException] if
     * the server refuses.
     */
    suspend fun cancelTabInvitesBy(tabId: String, uid: String)

    /** @throws AccessDeniedException if the server refuses */
    suspend fun fetchTabAccess(tabId: String): List<SharingRules.Access>

    /** How [uid] joined the tab [tabId], or null if there's no record of it */
    suspend fun fetchTabAccess(tabId: String, uid: String): SharingRules.Access?

    /**
     * So the playlist's members can join the tab. Throws [AccessDeniedException] if the server
     * refuses.
     */
    suspend fun shareTabVia(tabId: String, playlistId: String)

    /**
     * Adds what a chord following calibration found as a new report, to improve the defaults; needs a signed-in user,
     * and does nothing without a backend to send it to
     */
    suspend fun addChordFollowCalibration(report: ChordFollowCalibrationReport)

    /**
     * Adds how a stretch of chord following went as a new report, to improve following; needs a signed-in user,
     * and does nothing without a backend to send it to
     */
    suspend fun addChordFollowSession(report: ChordFollowSessionReport)

    /** Also when the server couldn't be reached */
    class NoInternetException : Exception {
        constructor() : super()
        constructor(message: String) : super(message)
        constructor(message: String, cause: Throwable) : super(message, cause)
    }

    /** A search or search suggestions request failed, or its answer couldn't be read */
    class SearchException(message: String, cause: Throwable) : Exception(message, cause)

    /** Tabs couldn't be fetched, or the answer couldn't be read */
    open class TabFetchException : Exception {
        constructor(message: String) : super(message)
        constructor(message: String, cause: Throwable) : super(message, cause)
    }

    /** The server won't return this content for legal reasons (HTTP 451) */
    class UnavailableForLegalReasonsException(message: String) : NotFoundException(message)

    companion object {
        /**
         * Firestore allows 30 disjunctions per query, and a signed-in fetch has three per tab:
         * approved, pending, or private and readable by the user.
         */
        const val MAX_TABS_PER_FETCH = 10
    }
}

/** What was asked for doesn't exist on the server */
open class NotFoundException(message: String, cause: Throwable? = null) : Exception(message, cause)

/** The server refused the request: the user isn't allowed to read or change this */
class AccessDeniedException(message: String, cause: Throwable? = null) : Exception(message, cause)
