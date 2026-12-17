package com.gbros.tabslite.utilities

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

/**
 * A tab's shared rating after the user rated it
 *
 * @param [rating] The tab's new average rating (0-5)
 * @param [votes] How many users have rated the tab
 * @param [stars] The stars saved for the user
 */
data class RatingResult(val rating: Double, val votes: Int, val stars: Int)

/**
 * The statuses the author of a tab can move it between
 */
enum class OwnTabStatus(val serverName: String) {
    /** Only the tab's readers can see it */
    Private(Tab.STATUS_PRIVATE),

    /** Submitted for review; anyone with its link can see it */
    Pending(Tab.STATUS_PENDING),
}

/**
 * Everything the app fetches from or sends to the network. Each edition and platform has its
 * implementation ([com.gbros.tabslite.data.firebase.BridgedTabsBackend] in the full edition on Android
 * and iOS, and
 * [com.gbros.tabslite.data.proxy.ProxyTabsBackend] in the foss edition); tests use an in-memory
 * fake.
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
     * Download the passed tabs (at most [MAX_TABS_PER_FETCH], see the Firestore disjunction limit):
     * public ones, and private ones the signed-in user can read. Tabs the user can't read are left
     * out.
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
     * user-created ones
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
     * @param tabId the tab the chords are on, if any, so reports of failed fetches name it
     * @return Map from chord name to its fingerings, empty for a chord the server has none of.
     * Chords that couldn't be fetched are left out.
     */
    suspend fun fetchChordVariations(chordIds: List<String>, tuning: ChordTuning, tabId: String? = null): Map<String, List<ChordVariation>>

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
     * Create a new tab as the signed-in user. The song details (name, artist, genre) are filled in
     * from the tab's song.
     *
     * [tab] is given its ID before it's sent. If the answer never came, sending a tab with that ID again
     * creates it only if the first one didn't arrive, and otherwise updates it.
     *
     * @param [isPrivate] keep it to the user (status `private`, readable only by them) rather than
     * submitting it for review (status `pending`)
     * @throws IllegalStateException if nobody is signed in
     * @return The created tab
     */
    suspend fun createTab(tab: TabRequestType, isPrivate: Boolean): Tab

    /**
     * Change the content and details of the signed-in user's own tab while it's private or waiting
     * for review, in place. [TabEditRequestType.summary] isn't used.
     *
     * @throws IllegalStateException if nobody is signed in
     */
    suspend fun updateOwnTab(update: TabEditRequestType)

    /**
     * Make the signed-in user's own private tab pending (submit it for review), or take a pending
     * one back to private (cancel the review)
     *
     * @throws IllegalStateException if nobody is signed in
     */
    suspend fun setOwnTabStatus(tabId: String, status: OwnTabStatus)

    /**
     * Delete the signed-in user's own private tab from the server, with its invites and access
     * records. Only a private tab can be deleted, not one waiting for review.
     *
     * @throws IllegalStateException if nobody is signed in
     * @throws AccessDeniedException if the server refuses
     */
    suspend fun deleteOwnTab(tabId: String)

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

    //#region sharing private tabs with people (see SharingRules)

    /**
     * Create the invite [secret] (`tabs/{tabId}/invites/{secret}`) to a private tab, made by the
     * signed-in user, waiting for the server. Its author and its readers can, with Pro.
     *
     * @throws AccessDeniedException if the server refuses
     */
    suspend fun createTabInvite(tabId: String, secret: String, invite: SharingRules.Invite)

    /**
     * The invite [secret] to the tab with [tabId], or null if there's no such invite. Any signed-in
     * user can read an invite whose secret they know.
     */
    suspend fun fetchTabInvite(tabId: String, secret: String): SharingRules.Invite?

    /**
     * Join a private tab as the signed-in user [uid], in one batch: its `access/{uid}` document set
     * to [access] (see [SharingRules.accessDocument]) with `joinedAt` the server's time, and [uid]
     * added to its `readers`. The server checks the invite, or the playlist, [access] names.
     *
     * @throws AccessDeniedException if the server refuses
     */
    suspend fun joinTab(tabId: String, uid: String, access: Map<String, Any>)

    /**
     * Take [uid] off a private tab's `readers` and delete their `access/{uid}` document, in one
     * batch: the signed-in user leaving a tab someone shared with them, or its author removing
     * someone.
     *
     * @throws AccessDeniedException if the server refuses
     */
    suspend fun removeTabReader(tabId: String, uid: String)

    /**
     * Whether the tab with [tabId] has invites that haven't expired by [nowMs]. Only its author can
     * list them all.
     *
     * @throws AccessDeniedException if the server refuses
     */
    suspend fun hasLiveTabInvites(tabId: String, nowMs: Long): Boolean

    /**
     * Delete the invites to the tab with [tabId] that haven't expired by [nowMs], whoever made
     * them, so their links stop working (its author only). People who joined stay.
     *
     * @throws AccessDeniedException if the server refuses
     */
    suspend fun cancelTabInvites(tabId: String, nowMs: Long)

    /**
     * Delete the invites to the tab with [tabId] that [uid] made, so they can't use one to come back
     * once they're removed (its author only)
     *
     * @throws AccessDeniedException if the server refuses
     */
    suspend fun cancelTabInvitesBy(tabId: String, uid: String)

    /**
     * How each reader joined the tab with [tabId] (its `access` documents). Only its author can
     * read them all.
     *
     * @throws AccessDeniedException if the server refuses
     */
    suspend fun fetchTabAccess(tabId: String): List<SharingRules.Access>

    /**
     * How [uid] joined the tab with [tabId], or null if there's no record of it. Readable by that
     * user and the tab's author.
     */
    suspend fun fetchTabAccess(tabId: String, uid: String): SharingRules.Access?

    /**
     * Add [playlistId] to the `shared_via` of the signed-in user's own private tab, so the
     * playlist's members can join it
     *
     * @throws AccessDeniedException if the server refuses
     */
    suspend fun shareTabVia(tabId: String, playlistId: String)

    //#endregion

    //#region errors

    /**
     * The device isn't connected to the internet (or the server couldn't be reached)
     */
    class NoInternetException : Exception {
        constructor() : super()
        constructor(message: String) : super(message)
        constructor(message: String, cause: Throwable) : super(message, cause)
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
         * The most tabs [fetchTabs] takes at once. Firestore allows 30 disjunctions per query, and a
         * signed-in fetch has three per tab: approved, pending, or private and readable by the user.
         */
        const val MAX_TABS_PER_FETCH = 10
    }
}

/**
 * The backend has no such tab, song, artist or list
 */
open class NotFoundException(message: String, cause: Throwable? = null) : Exception(message, cause)

/**
 * The server refused a request: the user isn't allowed to read or change this (for example, an
 * invite that expired or was deleted, or a tab that isn't shared with them)
 */
class AccessDeniedException(message: String, cause: Throwable? = null) : Exception(message, cause)
