package com.gbros.tabslite.data

import com.gbros.tabslite.utilities.AppLog
import com.gbros.tabslite.data.chord.ChordLookup
import com.gbros.tabslite.data.chord.ChordVariation
import com.gbros.tabslite.data.chord.ChordTuning
import com.gbros.tabslite.data.playlist.TabSuggestion
import com.gbros.tabslite.data.servertypes.SongRequestType
import com.gbros.tabslite.data.servertypes.TabEditRequestType
import com.gbros.tabslite.data.servertypes.TabRequestType
import com.gbros.tabslite.data.tab.Tab
import com.gbros.tabslite.data.tab.TabDraft
import com.gbros.tabslite.data.tab.TabSettings
import com.gbros.tabslite.data.tab.TabTuning
import com.gbros.tabslite.data.tab.TabType
import com.gbros.tabslite.utilities.NotFoundException
import com.gbros.tabslite.utilities.OwnTabStatus
import com.gbros.tabslite.utilities.RatingResult
import com.gbros.tabslite.utilities.ChordFetchReports
import com.gbros.tabslite.utilities.ErrorReports
import com.gbros.tabslite.utilities.TAG
import com.gbros.tabslite.utilities.TabsBackend
import com.gbros.tabslite.utilities.UsageMetrics
import com.gbros.tabslite.utilities.AccessDeniedException
import com.gbros.tabslite.data.sync.SharingException
import com.gbros.tabslite.data.sync.SharingProblem
import com.gbros.tabslite.data.sync.SharingRules
import com.gbros.tabslite.data.sync.withWriteTimeout
import kotlin.coroutines.cancellation.CancellationException
import kotlin.time.Clock
import kotlin.concurrent.atomics.AtomicReference
import kotlin.concurrent.atomics.fetchAndUpdate
import kotlin.concurrent.atomics.update
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map

/**
 * Tabs, songs, search and chord shapes: what's stored, and fetching what isn't. Everything fetched
 * is stored in the database, and screens show it from there.
 */
class TabRepository(
    private val dataAccess: DataAccess,
    private val backend: TabsBackend,
    /**
     * The time invites are made and checked by
     */
    private val clock: Clock = Clock.System,
) {

    //#region tabs

    /**
     * Whether the tab with [tabId] has its content stored, so it opens without a download
     */
    suspend fun isDownloaded(tabId: String): Boolean = dataAccess.existsWithContent(tabId)

    /**
     * Make sure the full tab (not just the part shown in search results) is stored, downloading it
     * if its content hasn't been downloaded yet, or if [forceDownload].
     *
     * A stored private tab that [viewerUid] didn't write is downloaded again each time, since its
     * author can stop sharing it: if the user can't read it any more, its stored content is
     * forgotten. Offline, the stored copy is used.
     *
     * A stored tab whose tuning isn't known ([Tab.hasUnknownDetails]) is downloaded again too, or
     * used as it is if it can't be.
     *
     * @param [viewerUid] the signed-in user, or null if nobody is signed in
     * @return the stored tab
     * @throws AccessLostException if the stored tab is private and the user can't read it any more
     */
    suspend fun load(tabId: String, forceDownload: Boolean = false, viewerUid: String? = null): Tab {
        val stored = if (dataAccess.existsWithContent(tabId)) dataAccess.getTabInstance(tabId) else null
        val recheckAccess = stored != null && stored.isPrivate && !stored.isWrittenBy(viewerUid)
        if (stored != null && !forceDownload && !recheckAccess) {
            return if (stored.hasUnknownDetails) loadLatest(tabId, viewerUid) else stored
        }

        AppLog.d(TAG, "Fetching tab $tabId from internet (force = $forceDownload, private = ${stored?.isPrivate})")
        return try {
            backend.fetchTab(tabId).also { dataAccess.upsert(it) }
        } catch (ex: TabsBackend.NoInternetException) {
            if (recheckAccess && !forceDownload) stored else throw ex
        } catch (ex: NotFoundException) {
            // a private tab whose content was already forgotten (e.g. the user left it) is still known
            val known = stored ?: dataAccess.getTabs(listOf(tabId)).firstOrNull()
            if (known?.isPrivate != true) throw ex
            // the author stopped sharing it, or the user signed out: keep only what search results would show
            AppLog.i(TAG, "Private tab $tabId isn't readable any more; forgetting its content")
            dataAccess.upsert(known.copy(content = "", readers = emptyList(), sharedVia = emptyList()))
            throw AccessLostException("Private tab $tabId isn't readable any more", ex)
        }
    }

    /**
     * The tab as the server has it now, stored here too, or the stored copy if it can't be
     * downloaded. For changing a tab, so the change doesn't undo newer ones.
     *
     * @throws AccessLostException if the stored tab is private and the user can't read it any more
     */
    suspend fun loadLatest(tabId: String, viewerUid: String? = null): Tab = try {
        load(tabId, forceDownload = true, viewerUid = viewerUid)
    } catch (ex: CancellationException) {
        throw ex
    } catch (ex: AccessLostException) {
        throw ex
    } catch (ex: Exception) {
        val stored = if (dataAccess.existsWithContent(tabId)) dataAccess.getTabInstance(tabId) else throw ex
        AppLog.w(TAG, "Couldn't download tab $tabId again; using the stored copy", ex)
        stored
    }

    /**
     * A private tab the user could read isn't shared with them any more
     */
    class AccessLostException(message: String, cause: Throwable? = null) : NotFoundException(message, cause)

    /**
     * How many open screens show each tab, so [clearUnusedContent] keeps their content
     */
    private val openTabCounts = AtomicReference<Map<String, Int>>(emptyMap())

    /**
     * Keep the content of the tab with [tabId] while a screen shows it, until [releaseContent]
     */
    fun holdContent(tabId: String) {
        openTabCounts.update { counts -> counts + (tabId to (counts[tabId] ?: 0) + 1) }
    }

    /**
     * Undo one [holdContent]
     */
    fun releaseContent(tabId: String) {
        openTabCounts.update { counts ->
            val count = counts[tabId] ?: return@update counts
            if (count <= 1) counts - tabId else counts + (tabId to count - 1)
        }
    }

    /**
     * Forget the downloaded content of the tabs that aren't in a playlist (Favorites and Popular
     * included) or open, to free space. They're downloaded again when next opened.
     *
     * @return how many tabs' content was forgotten
     */
    suspend fun clearUnusedContent(): Int {
        val open = openTabCounts.load().keys.toList()
        return dataAccess.clearContentOfTabsNotInPlaylists(open)
    }

    /**
     * Every stored version of a song that's listed with it. Anyone with a pending tab's link can
     * open it, but pending, private and taken-down tabs are only listed among their song's versions
     * if they're [includeTabId] (the tab that's open), written by [viewerUid] (the signed-in user)
     * or saved in a playlist.
     */
    fun observeVersions(songId: String, includeTabId: String? = null, viewerUid: String? = null): Flow<List<Tab>> =
        dataAccess.getTabsBySongId(songId, includeTabId, viewerUid)

    /**
     * Store every version of a song, including ones other users created, which search doesn't return
     */
    suspend fun refreshVersions(songId: String) {
        dataAccess.upsertAll(backend.fetchTabsBySongId(songId))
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

    //#region drafts

    /**
     * The unfinished tab the user saved on this device for [editor] (see [TabDraft.editor]), if any
     */
    suspend fun draft(editor: String): String? = dataAccess.getTabDraft(editor)

    /**
     * Keep [draft] for [editor], replacing the one it had
     */
    suspend fun saveDraft(editor: String, draft: String) = dataAccess.saveTabDraft(TabDraft(editor, draft))

    suspend fun deleteDraft(editor: String) = dataAccess.deleteTabDraft(editor)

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
         * are no more results. If the page can't be fetched (it throws, or the caller gives up on
         * it), the next call asks for the same page again.
         */
        suspend fun nextPage(): List<Tab> {
            var retriesLeft = 3
            while (retriesLeft-- > 0) {
                try {
                    // only move on once the page has arrived, so a page that failed or was cancelled
                    // (e.g. timed out) is asked for again next time rather than skipped
                    val results = fetchPage(currentPage + 1)
                    if (results.isNotEmpty()) {
                        currentPage++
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
            AppLog.d(TAG, "starting search page $page artist $artistId")
            val hasQuery = query.isNotBlank()
            val hasArtistFilter = !artistId.isNullOrBlank() && artistId != "0"
            val searchResult = try {
                backend.search(query, artistId, page, types)
            } catch (ex: CancellationException) {
                throw ex // the user left, or the screen gave up waiting: not a failed search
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

                AppLog.d(TAG, "Successful search, page $page.  Results: ${searchResult.getSongs().size}")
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
     * The stored shapes in [tuning] of the chord with exactly this name (see [ChordShapes.name])
     */
    fun observeChordVariations(chord: String, tuning: ChordTuning): Flow<List<ChordVariation>> =
        dataAccess.observeChordVariations(chord, tuning.instrument, tuning.notes)

    /**
     * One stored shape for each of [chords] that has any, in [tuning], in the order of [chords]
     * (the order a tab's chords are first played in), under the name it has there even if its
     * shapes are stored under another spelling.
     */
    fun observeFirstChordVariations(chords: List<String>, tuning: ChordTuning): Flow<List<ChordVariation>> {
        val names = chords.associateWith { ChordLookup.lookupName(it) }
        return dataAccess.observeFirstChordVariations(names.values.distinct(), tuning.instrument, tuning.notes).map { stored ->
            val byName = stored.associateBy { it.chordId }
            names.mapNotNull { (chord, name) ->
                val variation = byName[name] ?: return@mapNotNull null
                // two spellings of a chord in one tab share a shape, and lists need each item's ID to be its own
                if (chord == name) variation else variation.copy(varId = "$chord:${variation.varId}", chordId = chord)
            }
        }
    }

    /**
     * What [downloadChords] found for a chord
     */
    sealed class ChordShapes {
        /** Its shapes are stored, under [name] */
        data class Found(val name: String) : ChordShapes()

        /**
         * The server has no shapes for it. [simplerName] is a simpler chord whose shapes are stored,
         * to show instead, or null if there's none.
         */
        data class Missing(val simplerName: String?) : ChordShapes()

        /** Whether the server has shapes for it couldn't be found out, e.g. offline */
        data object Failed : ChordShapes()
    }

    /**
     * The chords the server had no shapes for, so each is only asked for once until the app restarts
     */
    private val missingChords = AtomicReference<Set<Pair<String, ChordTuning>>>(emptySet())
    private val reportedChords = AtomicReference<Set<Pair<String, ChordTuning>>>(emptySet())

    /**
     * Make sure the shapes for each of [chords] are stored for [tuning], downloading the ones that
     * aren't. For a chord the server has none of, which is reported, those of a simpler chord are
     * stored instead. [tabId] is the tab they're on, if any, which the reports name.
     */
    suspend fun downloadChords(chords: List<String>, tuning: ChordTuning, tabId: String? = null): Map<String, ChordShapes> {
        val names = chords.associateWith { ChordLookup.lookupName(it) }
        val stored = storeChords(names.values, tuning, tabId).toMutableSet()
        val missing = names.filterValues { it !in stored && isMissing(it, tuning) }
        missing.values.distinct().forEach { reportMissing(it, tuning, tabId) }

        val simpler = missing.keys.associateWith { ChordLookup.simplerNames(it).take(MAX_SIMPLER_CHORDS) }
        val simplerNames = simpler.values.flatten()
        if (simplerNames.isNotEmpty()) stored += storeChords(simplerNames, tuning, tabId)

        return names.mapValues { (chord, name) ->
            val candidates = simpler[chord]
            when {
                name in stored -> ChordShapes.Found(name)
                candidates == null -> ChordShapes.Failed
                else -> {
                    // the best one that might have shapes: if it couldn't be fetched, the answer isn't known yet
                    val best = candidates.firstOrNull { !isMissing(it, tuning) }
                    if (best == null || best in stored) ChordShapes.Missing(best) else ChordShapes.Failed
                }
            }
        }
    }

    /**
     * Store the shapes of the chords with exactly these [names] that aren't stored yet or known to
     * be missing
     *
     * @return the ones that are stored now
     */
    private suspend fun storeChords(names: Collection<String>, tuning: ChordTuning, tabId: String?): Set<String> {
        val wanted = names.distinct()
        val stored = dataAccess.findAll(wanted, tuning.instrument, tuning.notes).toSet()
        val needed = wanted.filter { it !in stored && !isMissing(it, tuning) }
        if (needed.isEmpty()) return stored
        val (found, empty) = backend.fetchChordVariations(needed, tuning, tabId).entries.partition { it.value.isNotEmpty() }
        dataAccess.insertAll(found.flatMap { it.value })
        missingChords.update { missing -> missing + empty.map { it.key to tuning } }
        return stored + found.map { it.key }
    }

    private fun isMissing(name: String, tuning: ChordTuning): Boolean = (name to tuning) in missingChords.load()

    private fun reportMissing(name: String, tuning: ChordTuning, tabId: String?) {
        val reported = reportedChords.fetchAndUpdate { it + (name to tuning) }
        if ((name to tuning) in reported) return
        AppLog.w(TAG, "No chord shapes for $name on ${tuning.instrument} in ${tuning.notes} (tab $tabId)")
        ChordFetchReports.notFound(name, tuning, tabId)
    }

    //#endregion

    //#region creating songs and tabs

    /**
     * Submit a new song for review
     *
     * @return the new song's ID
     */
    suspend fun createSong(song: SongRequestType): String = withWriteTimeout { backend.createSong(song) }

    /**
     * The song's name and artist, or null if there's no song with that ID
     */
    suspend fun fetchSongDetails(songId: String): SongRequestType? = backend.fetchSongDetails(songId)

    /**
     * The ID of the artist with this name
     *
     * @throws com.gbros.tabslite.utilities.NotFoundException if there's no such artist
     */
    suspend fun findArtistId(artistName: String): String = backend.fetchArtistId(artistName)

    /**
     * @return the new artist's ID
     */
    suspend fun createArtist(artistName: String): String = withWriteTimeout { backend.createArtist(artistName) }

    /**
     * Create a new tab as the signed-in user, private or submitted for review, and store it
     *
     * @param [isPrivate] keep it to the user instead of submitting it for review
     * @return the stored tab
     * @throws TabsBackend.NoInternetException if the server didn't answer in time. It may still get the tab later,
     * so to try again, send the tab with the ID [tab] was given, which doesn't add it twice.
     */
    suspend fun createTab(tab: TabRequestType, isPrivate: Boolean): Tab =
        withWriteTimeout { backend.createTab(tab, isPrivate) }.also { dataAccess.upsert(it) }

    /**
     * Change the signed-in user's own private or pending tab in place, and store the change
     */
    suspend fun updateOwnTab(update: TabEditRequestType) {
        withWriteTimeout { backend.updateOwnTab(update) }
        val stored = dataAccess.getTabInstance(update.tab_id)
        dataAccess.upsert(
            stored.copy(
                content = update.content,
                versionDescription = update.version_description,
                difficulty = update.difficulty,
                // a blank tuning marks a stored tab whose details aren't known (Tab.hasUnknownDetails), as TabRequestType.toTab avoids too
                tuning = update.tuning.ifBlank { TabTuning.Standard.notes },
                capo = update.capo,
            )
        )
    }

    /**
     * Submit the signed-in user's own private [tab] for review, or take it back to private while
     * it's waiting for review, and store the change
     */
    suspend fun setOwnTabStatus(tab: Tab, status: OwnTabStatus) {
        withWriteTimeout { backend.setOwnTabStatus(tab.tabId, status) }
        val readers = if (status == OwnTabStatus.Private) (tab.readers + tab.contributorUserId).distinct() else tab.readers
        dataAccess.upsert(dataAccess.getTabInstance(tab.tabId).copy(status = status.serverName, readers = readers))
    }

    /**
     * Delete the signed-in user's own private [tab] from the server and from here, playlists
     * included. People it was shared with lose access; their copies go when they next open it.
     */
    suspend fun deleteOwnTab(tab: Tab) {
        withWriteTimeout { backend.deleteOwnTab(tab.tabId) }
        dataAccess.deleteTab(tab.tabId)
    }

    //#region sharing private tabs with people

    /**
     * A new invite link to the private [tab], made by [uid]: its author or someone it's shared
     * with, with Tabs Lite Pro. Whoever opens it within [SharingRules.INVITE_LIFETIME] and signs in
     * can read the tab.
     *
     * @throws SharingException if the user can't invite people to it
     */
    suspend fun invite(tab: Tab, uid: String?, isPro: Boolean): String {
        if (uid == null) throw SharingException(SharingProblem.SignInNeeded, "Sign in to share tabs")
        if (!tab.isPrivate || uid !in tab.readers) throw SharingException(SharingProblem.NotShareable, "Tab ${tab.tabId} isn't private, or isn't shared with the user")
        if (!isPro) throw SharingException(SharingProblem.ProNeeded, "Inviting people needs Pro")
        val secret = SharingRules.newSecret()
        try {
            withWriteTimeout { backend.createTabInvite(tab.tabId, secret, SharingRules.newInvite(uid, clock.now().toEpochMilliseconds())) }
        } catch (ex: AccessDeniedException) {
            // taken down, no longer private, or no longer shared with the user
            throw SharingException(SharingProblem.NotShareable, "The server refused an invite to tab ${tab.tabId}", ex)
        }
        return SharingRules.inviteLink(SharingRules.Target.Tab, tab.tabId, secret)
    }

    /**
     * Join a private tab with the invite [secret] from its link, as [uid], showing [name] to its
     * author, and store it. Does nothing more than store it if the user can already read it.
     *
     * @return the stored tab
     * @throws SharingException if the invite can't be used
     */
    suspend fun join(tabId: String, secret: String, name: String, uid: String?): Tab {
        if (uid == null) throw SharingException(SharingProblem.SignInNeeded, "Sign in to join a tab")
        // already one of its readers, its author, or it's public
        fetchReadable(tabId)?.let { return it }

        val invite = backend.fetchTabInvite(tabId, secret)
        when (val check = SharingRules.checkInvite(invite, clock.now().toEpochMilliseconds())) {
            SharingRules.InviteCheck.Missing -> throw SharingException(SharingProblem.InviteNotWorking, "No such invite to tab $tabId")
            SharingRules.InviteCheck.Expired -> throw SharingException(SharingProblem.InviteExpired, "The invite to tab $tabId expired")
            is SharingRules.InviteCheck.Live -> try {
                withWriteTimeout { backend.joinTab(tabId, uid, SharingRules.accessDocument(uid, name, SharingRules.Via.Invite(secret, check.by))) }
            } catch (ex: AccessDeniedException) {
                throw SharingException(SharingProblem.InviteNotWorking, "The server refused joining tab $tabId", ex)
            }
        }
        return fetchReadable(tabId) ?: throw SharingException(SharingProblem.InviteNotWorking, "Tab $tabId isn't readable after joining")
    }

    /**
     * Whether the user can read the tab with [tabId] now, as the server says; stores it if so
     */
    suspend fun canRead(tabId: String): Boolean = fetchReadable(tabId) != null

    /**
     * The tab with [tabId] from the server if the user can read it, stored; null if they can't
     */
    private suspend fun fetchReadable(tabId: String): Tab? = try {
        backend.fetchTab(tabId).also { dataAccess.upsert(it) }
    } catch (ex: NotFoundException) {
        null
    }

    /**
     * Stop having access to the private [tab] someone shared with [uid]. Its content is forgotten.
     */
    suspend fun leave(tab: Tab, uid: String) {
        withWriteTimeout { backend.removeTabReader(tab.tabId, uid) }
        dataAccess.upsert(dataAccess.getTabInstance(tab.tabId).copy(content = "", readers = tab.readers - uid, sharedVia = emptyList()))
    }

    /**
     * Who the author's private [tab] is shared with: everyone in its readers but them, with the
     * name each chose, as the server has it now
     */
    suspend fun peopleWithAccess(tab: Tab): List<SharingRules.Access> {
        val fresh = backend.fetchTab(tab.tabId).also { dataAccess.upsert(it) }
        return SharingRules.peopleWithAccess(fresh.readers, backend.fetchTabAccess(tab.tabId), fresh.contributorUserId)
    }

    /**
     * Whether the author's private [tab] has invite links that still work, which someone removed
     * could use to come back
     */
    suspend fun hasLiveInvites(tab: Tab): Boolean = backend.hasLiveTabInvites(tab.tabId, clock.now().toEpochMilliseconds())

    /**
     * Cancel the author's private [tab]'s invite links that still work, whoever made them, for
     * everyone who hasn't joined yet
     */
    suspend fun cancelInviteLinks(tab: Tab) = withWriteTimeout { backend.cancelTabInvites(tab.tabId, clock.now().toEpochMilliseconds()) }

    /**
     * Stop sharing the author's private [tab] with the person with [readerUid]. Invite links they
     * made to it are cancelled first, so they can't use one to come back.
     */
    suspend fun removeReader(tab: Tab, readerUid: String) {
        withWriteTimeout { backend.cancelTabInvitesBy(tab.tabId, readerUid) }
        withWriteTimeout { backend.removeTabReader(tab.tabId, readerUid) }
        val stored = dataAccess.getTabInstance(tab.tabId)
        dataAccess.upsert(stored.copy(readers = stored.readers - readerUid))
    }

    //#endregion

    /**
     * Submit a suggested fix to a tab for review. Once a moderator approves it, it replaces the tab's content.
     */
    suspend fun submitEdit(edit: TabEditRequestType) = withWriteTimeout { backend.submitTabEdit(edit) }

    /**
     * The signed in user's suggested fix to the tab with [tabId] that's still waiting for review, if any
     */
    suspend fun fetchMyEdit(tabId: String): TabEditRequestType? = backend.fetchMyTabEdit(tabId)

    //#endregion

    companion object {
        /**
         * How many simpler chords to look for in place of one with no shapes
         */
        private const val MAX_SIMPLER_CHORDS = 3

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
