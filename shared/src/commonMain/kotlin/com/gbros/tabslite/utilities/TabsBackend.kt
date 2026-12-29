package com.gbros.tabslite.utilities

import com.gbros.tabslite.data.filter.SearchScope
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
import com.gbros.tabslite.data.tab.ReviewResponse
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
    /** Whether to show the store's review sheet now: true at most once per account, and never unless asked for */
    val askForReview: Boolean = false,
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
     * [page] is 1-indexed and [types] must not be empty; a blank [title] with an [artistId] lists the
     * artist's songs. [SearchRequestType.hasMore] is false on the last page.
     */
    suspend fun search(title: String, artistId: String? = null, page: Int, types: Set<TabType> = TabType.DEFAULT_SEARCH_TYPES): SearchRequestType

    /**
     * Keyed by [com.gbros.tabslite.data.TabRepository.suggestionKey] of [query]; the list is empty if
     * there are none. Null for a query with nothing to look up. With [scope], which can't be the lyrics, only artists or only titles.
     */
    suspend fun searchSuggest(query: String, scope: SearchScope? = null): SearchSuggestions?

    /** Counts an anonymous view of the song [songId], maybe later and in a batch; never throws, and may do nothing */
    suspend fun recordTabView(songId: String)

    /** Sends the views [recordTabView] is holding, as when the app goes to the background; never throws */
    suspend fun flushTabViews()

    /** Tabs the user can't read are left out. Throws [NotFoundException] if none of the tabs exist. */
    suspend fun fetchTabs(tabIds: List<String>): List<Tab>

    /** @throws NotFoundException if the tab doesn't exist */
    suspend fun fetchTab(tabId: String): Tab = fetchTabs(listOf(tabId)).first()

    /** Anyone's private or taken-down tab, which only admins can read. Throws [NotFoundException] if it isn't one, or the user isn't an admin. */
    suspend fun fetchTabAsAdmin(tabId: String): Tab

    /** Everyone's private and taken-down tabs of a song, which only admins can read; none if the user isn't an admin */
    suspend fun fetchHiddenTabsBySongId(songId: String): List<Tab>

    /** Page [page] (1-based) of the popular songs, most popular first; [SearchRequestType.getSongs] has the most voted version of each, without content */
    suspend fun fetchTopTabs(page: Int): SearchRequestType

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
     * Returns the existing song with the same name, artist and genre if there is one. The genre is empty if it isn't known.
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

    /**
     * [resubmit] submits a declined tab for review again with the change, which is the only way to change one.
     * [forgetAnswer] forgets what moderators said about the tab as it was, for one that's reviewed again.
     * [TabEditRequestType.summary] isn't used. Throws [IllegalStateException] if nobody is signed in.
     */
    suspend fun updateOwnTab(update: TabEditRequestType, resubmit: Boolean = false, forgetAnswer: Boolean = resubmit)

    /**
     * Makes the signed in admin's tab with [tabId], or their fix to it ([isFix]), public without a review. It must be
     * submitted already. False if it still has to wait, as a fix to a tab that's waiting for review itself does.
     * Throws if they aren't an admin, or it can't be published.
     */
    suspend fun publishSubmission(tabId: String, isFix: Boolean): Boolean

    /** Also forgets the moderators' answer about the tab. Throws [IllegalStateException] if nobody is signed in. */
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

    /**
     * Makes the signed in user the author of those of [tabIds] (at most [MAX_CLAIMED_TABS]) that have none, and returns
     * the ones that are theirs now. The first account to claim a tab gets it, as nothing says who wrote it.
     */
    suspend fun claimTabs(tabIds: List<String>): List<String>

    /**
     * [stars] is 1-5; replaces the user's earlier rating of the tab if they have one. [canAskForReview] says the app can show
     * the store's review sheet, so a first 5-star rating uses up the account's one prompt ([RatingResult.askForReview]).
     */
    suspend fun rateTab(tabId: String, stars: Int, canAskForReview: Boolean = false): RatingResult

    /** Null if they haven't rated it or nobody is signed in */
    suspend fun fetchMyRating(tabId: String): Int?

    /** Null if they haven't written one or nobody is signed in */
    suspend fun fetchMyNote(tabId: String): String?

    /** A blank [text] deletes the note. */
    suspend fun saveMyNote(tabId: String, text: String)

    /** Also forgets the moderators' answer to an earlier one. Throws [IllegalStateException] if nobody is signed in. */
    suspend fun submitTabEdit(edit: TabEditRequestType)

    /** Null if there isn't one or nobody is signed in */
    suspend fun fetchMyTabEdit(tabId: String): TabEditRequestType?

    /** What moderators answered about the signed in user's tabs and fixes that the user isn't done with, the latest for each tab; empty if nobody is signed in */
    suspend fun fetchReviewResponses(): List<ReviewResponse>

    /** The answer about the user's own tab, or their fix to it if [isFix]. Throws [IllegalStateException] if nobody is signed in. */
    suspend fun markReviewResponseRead(tabId: String, isFix: Boolean)

    /** As [markReviewResponseRead]. Does nothing if there's none. */
    suspend fun deleteReviewResponse(tabId: String, isFix: Boolean)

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

        /** The most tabs the server claims in one [claimTabs] */
        const val MAX_CLAIMED_TABS = 100
    }
}

/** What was asked for doesn't exist on the server */
open class NotFoundException(message: String, cause: Throwable? = null) : Exception(message, cause)

/** The server refused the request: the user isn't allowed to read or change this */
class AccessDeniedException(message: String, cause: Throwable? = null) : Exception(message, cause)
