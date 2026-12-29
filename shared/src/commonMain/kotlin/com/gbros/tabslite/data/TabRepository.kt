package com.gbros.tabslite.data

import com.gbros.tabslite.data.filter.SearchScope
import com.gbros.tabslite.data.filter.SearchCompletion
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.distinctUntilChanged
import com.gbros.tabslite.utilities.AppLog
import com.gbros.tabslite.audio.ChordFollowCalibrationReport
import com.gbros.tabslite.audio.ChordFollowRecording
import com.gbros.tabslite.audio.ChordFollowSessionReport
import com.gbros.tabslite.data.chord.ChordLookup
import com.gbros.tabslite.data.chord.ChordVariation
import com.gbros.tabslite.data.chord.ChordTuning
import com.gbros.tabslite.data.playlist.TabSuggestion
import com.gbros.tabslite.data.servertypes.SongRequestType
import com.gbros.tabslite.data.servertypes.TabEditRequestType
import com.gbros.tabslite.data.servertypes.TabRequestType
import com.gbros.tabslite.data.tab.DraftSummary
import com.gbros.tabslite.data.tab.SuggestedFix
import com.gbros.tabslite.data.tab.Tab
import com.gbros.tabslite.data.tab.TabDraft
import com.gbros.tabslite.data.tab.TabSettings
import com.gbros.tabslite.data.tab.TabTuning
import com.gbros.tabslite.data.tab.TabType
import com.gbros.tabslite.data.tab.kindKey
import com.gbros.tabslite.utilities.NotFoundException
import com.gbros.tabslite.utilities.OwnTabStatus
import com.gbros.tabslite.utilities.RatingResult
import com.gbros.tabslite.utilities.ChordFetchReports
import com.gbros.tabslite.utilities.ErrorReports
import com.gbros.tabslite.utilities.TAG
import com.gbros.tabslite.utilities.TabsBackend
import com.gbros.tabslite.utilities.UsageMetrics
import com.gbros.tabslite.utilities.NetworkConditions
import com.gbros.tabslite.utilities.RemoteSettings
import com.gbros.tabslite.utilities.secureRandomBytes
import kotlin.random.Random
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlin.concurrent.atomics.AtomicBoolean
import com.gbros.tabslite.utilities.AccessDeniedException
import com.gbros.tabslite.data.sync.SharingException
import com.gbros.tabslite.data.sync.SharingProblem
import com.gbros.tabslite.data.sync.SharingRules
import com.gbros.tabslite.data.sync.WriteQueuedException
import com.gbros.tabslite.data.sync.withQueuedWriteTimeout
import com.gbros.tabslite.data.sync.withWriteTimeout
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.withTimeoutOrNull
import kotlin.coroutines.cancellation.CancellationException
import kotlin.time.Clock
import kotlin.concurrent.atomics.AtomicReference
import kotlin.concurrent.atomics.fetchAndUpdate
import kotlin.concurrent.atomics.update
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.launch
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map

/** Everything fetched is stored in the database, and screens show it from there. */
class TabRepository(
    /** Where tabs, drafts, search suggestions and chord shapes are stored */
    private val dataAccess: DataAccess,
    /** Where tabs, search results, chord shapes and songs are fetched from and sent to */
    private val backend: TabsBackend,
    /** The time invites are made and checked by */
    private val clock: Clock = Clock.System,
    /** For uploads that must finish after the screen that started them closes */
    private val scope: CoroutineScope,
    /** How many chord following sessions to record frame by frame */
    private val remoteSettings: RemoteSettings = RemoteSettings.None,
    /** When recordings may be uploaded */
    private val network: NetworkConditions = NetworkConditions.Unknown,
    /** Where recordings are uploaded */
    private val recordingStore: ChordFollowRecordingStore = ChordFollowRecordingStore.None,
    /** Picks which sessions are recorded */
    private val random: Random = Random,
    /** Whether the user can open everyone's private and taken-down tabs now ([AccountRepository.awaitIsAdmin]) */
    private val isAdmin: suspend () -> Boolean = { false },
) {

    /** Whether the tab with [tabId] is stored with its content */
    suspend fun isDownloaded(tabId: String): Boolean = dataAccess.existsWithContent(tabId)

    /**
     * A stored private tab, someone else's taken-down one (which only admins can read), or one [viewerUid] wrote that
     * isn't approved, is downloaded again each time, since it may have changed: throws [AccessLostException] if the user
     * can't read it any more. The author always keeps their copy.
     */
    suspend fun load(tabId: String, forceDownload: Boolean = false, viewerUid: String? = null): Tab {
        val stored = if (dataAccess.existsWithContent(tabId)) dataAccess.getTabInstance(tabId) else null
        val own = stored?.takeIf { it.isUnpublishedBy(viewerUid) }
        val recheckAccess = stored != null && own == null && stored.isHiddenFrom(viewerUid)
        if (stored != null && !forceDownload && !recheckAccess && own == null) {
            return if (stored.hasUnknownDetails) loadLatest(tabId, viewerUid) else stored
        }

        AppLog.d(TAG, "Fetching tab $tabId from internet (force = $forceDownload, private = ${stored?.isPrivate})")
        return try {
            // the author's own copy is worth showing without a long wait for a server that doesn't answer
            val fetched = if (own != null && !forceDownload) withTimeoutOrNull(OWN_TAB_RECHECK_TIMEOUT_MS) { backend.fetchTab(tabId) } ?: return own else fetchToOpen(tabId)
            store(fetched)
        } catch (ex: CancellationException) {
            throw ex
        } catch (ex: NotFoundException) {
            if (own != null) return keepOwnCopy(own)
            // a private tab whose content was already forgotten (e.g. the user left it) is still known
            val known = stored ?: dataAccess.getTabs(listOf(tabId)).firstOrNull()
            if (known?.isHiddenFrom(viewerUid) != true) throw ex
            // the author stopped sharing it, or the user signed out or isn't an admin any more (or turned admin mode off): keep only what search results would show
            AppLog.i(TAG, "The ${known.status} tab $tabId isn't readable any more; forgetting its content")
            dataAccess.upsert(known.copy(content = "", readers = emptyList(), sharedVia = emptyList()))
            throw AccessLostException("The ${known.status} tab $tabId isn't readable any more", ex)
        } catch (ex: Exception) {
            if (forceDownload) throw ex
            if (own != null) {
                AppLog.i(TAG, "Couldn't check the user's own tab $tabId; showing the stored copy", ex)
                own
            } else if (recheckAccess && ex is TabsBackend.NoInternetException) {
                stored
            } else {
                throw ex
            }
        }
    }

    /** The tab from the server, for showing it. Only this looks with an admin's access: joining a tab has to see whether it's shared with them. */
    private suspend fun fetchToOpen(tabId: String): Tab = try {
        backend.fetchTab(tabId)
    } catch (ex: NotFoundException) {
        if (!isAdmin()) throw ex
        backend.fetchTabAsAdmin(tabId)
    }

    /** Whether only some accounts can read this tab, and being its author isn't why [viewerUid] could */
    private fun Tab.isHiddenFrom(viewerUid: String?): Boolean = isPrivate || (status == Tab.STATUS_TAKEDOWN && !isWrittenBy(viewerUid))

    /** Downloads the tabs with [tabIds] again, whatever is stored; ones the user can't read are left as they are */
    suspend fun refresh(tabIds: List<String>) {
        for (chunk in tabIds.chunked(TabsBackend.MAX_TABS_PER_FETCH)) {
            try {
                backend.fetchTabs(chunk).forEach { store(it) }
            } catch (ex: NotFoundException) {
                AppLog.i(TAG, "None of the tabs to refresh are readable", ex)
            }
        }
    }

    /** Stores [fetched] and returns it as stored: with the content already here if the server's is blank, as this may be the last copy */
    private suspend fun store(fetched: Tab): Tab {
        val storedContent = if (fetched.content.isBlank()) dataAccess.getTabs(listOf(fetched.tabId)).firstOrNull()?.content else null
        val tab = if (storedContent.isNullOrBlank()) fetched else fetched.copy(content = storedContent)
        dataAccess.upsert(tab)
        return tab
    }

    /**
     * For the user's own tab [stored] that the server won't return: its content is kept, as this may be the last copy.
     * One that was pending or declined was deleted elsewhere, since its author can read it whatever its status becomes.
     */
    private suspend fun keepOwnCopy(stored: Tab): Tab {
        AppLog.i(TAG, "The user's own ${stored.status} tab ${stored.tabId} isn't readable any more; keeping the stored copy")
        if (stored.status != Tab.STATUS_PENDING && stored.status != Tab.STATUS_REJECTED) return stored
        return stored.copy(status = Tab.STATUS_GONE).also { dataAccess.upsert(it) }
    }

    /**
     * For changing a tab, so the change doesn't undo newer ones. Falls back to the stored copy if it
     * can't be downloaded, except that [AccessLostException] is rethrown.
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

    /** A private tab the user could read isn't shared with them any more */
    class AccessLostException(message: String, cause: Throwable? = null) : NotFoundException(message, cause)

    /** So [clearUnusedContent] keeps the content of tabs open screens show */
    private val openTabCounts = AtomicReference<Map<String, Int>>(emptyMap())

    /** Until [releaseContent] */
    fun holdContent(tabId: String) {
        openTabCounts.update { counts -> counts + (tabId to (counts[tabId] ?: 0) + 1) }
    }

    /** Undoes one [holdContent] */
    fun releaseContent(tabId: String) {
        openTabCounts.update { counts ->
            val count = counts[tabId] ?: return@update counts
            if (count <= 1) counts - tabId else counts + (tabId to count - 1)
        }
    }

    /** They're downloaded again when next opened. Returns how many tabs' content was forgotten. */
    suspend fun clearUnusedContent(): Int {
        val open = openTabCounts.load().keys.toList()
        return dataAccess.clearContentOfUnsavedTabs(open)
    }

    /**
     * Pending, private and taken-down tabs are only listed if they're [includeTabId] (the tab that's open), written
     * by [viewerUid], saved in a playlist, or pending and maybe submitted here by version 4.2.0 or older.
     */
    fun observeVersions(songId: String, includeTabId: String? = null, viewerUid: String? = null): Flow<List<Tab>> =
        dataAccess.getTabsBySongId(songId, includeTabId, viewerUid)

    /** Including ones other users created, which search doesn't return */
    suspend fun refreshVersions(songId: String) {
        dataAccess.upsertAll(backend.fetchTabsBySongId(songId))
        songsWithVersions.update { it + songId }
    }

    /** The songs whose versions were all fetched since the app started */
    private val songsWithVersions = AtomicReference(emptySet<String>())

    /** [refreshVersions], unless that worked since the app started, since every version fetched is a billed read */
    suspend fun refreshVersionsOnce(songId: String) {
        if (songId.isNotBlank() && songId !in songsWithVersions.load()) refreshVersions(songId)
    }

    /** Everyone's private and taken-down versions of a song, for admins with admin mode on; never stored, so turning it off leaves none behind */
    suspend fun hiddenVersions(songId: String): List<Tab> = if (isAdmin()) backend.fetchHiddenTabsBySongId(songId) else emptyList()

    /**
     * [Tab.versionsCount] can't tell whether some are missing: search sets it from one page of
     * results, and Firestore's copy is often stale.
     */
    suspend fun refreshVersionsIfMissing(tab: Tab, force: Boolean = false) {
        if (tab.songId.isBlank()) return
        if (!force) {
            val othersStored = observeVersions(tab.songId).first().any { it.kindKey == tab.kindKey && it.tabId != tab.tabId && it.status != Tab.STATUS_PENDING }
            if (othersStored) return
        }
        refreshVersions(tab.songId)
    }

    /** The stored tabs whose song is named exactly [songName]: only approved ones, unless [allowPending] */
    fun observeExactMatches(songName: String, allowPending: Boolean): Flow<List<Tab>> = dataAccess.getTabsBySongName(songName, allowPending)

    /** Fetches and stores the tabs whose song is named exactly [songName] */
    suspend fun refreshExactMatches(songName: String, allowPending: Boolean) {
        dataAccess.upsertAll(backend.fetchTabsBySongName(songName, allowPending))
    }

    /**
     * Whenever an account signs in, makes it the author of the tabs in [Preference.OLD_TABS_TO_CLAIM], until that works
     * once. Collects [signedInUid] for as long as the app runs. Calls [onClaimed] when the account got any, as the
     * moderators' answers to them are its too then.
     */
    suspend fun claimOldTabsOnSignIn(signedInUid: Flow<String?>, onClaimed: () -> Unit) = signedInUid.filterNotNull().collect { uid ->
        try {
            if (claimOldTabs(uid)) onClaimed()
        } catch (ex: CancellationException) {
            throw ex
        } catch (ex: Exception) {
            // tried again when the app next starts
            ErrorReports.unexpected(TAG, "Couldn't claim the tabs from an older version", ex, "tab.claim_old")
        }
    }

    /** Claims the old tabs for the account [uid], then forgets which they were, so no other account claims them. Returns whether it got any. */
    private suspend fun claimOldTabs(uid: String): Boolean {
        val tabIds = dataAccess.getPreferenceValue(Preference.OLD_TABS_TO_CLAIM)?.split(',').orEmpty()
        if (tabIds.isEmpty()) return false
        var claimedAny = false
        for (chunk in tabIds.chunked(TabsBackend.MAX_CLAIMED_TABS)) {
            val claimed = backend.claimTabs(chunk)
            dataAccess.setAuthor(claimed, uid)
            if (claimed.isNotEmpty()) claimedAny = true
        }
        dataAccess.deletePreference(Preference.OLD_TABS_TO_CLAIM)
        return claimedAny
    }

    /** [stars] is 1-5; it replaces the user's earlier rating of the tab. See [TabsBackend.rateTab] for [canAskForReview]. */
    suspend fun rateTab(tab: Tab, stars: Int, canAskForReview: Boolean = false): RatingResult {
        val result = backend.rateTab(tab.tabId, stars, canAskForReview)
        // the stored tab may have changed since the screen loaded [tab]
        changeStored(tab.tabId) { it.copy(rating = result.rating, votes = result.votes) }
        return result
    }

    /** Null if they haven't rated it or nobody is signed in */
    suspend fun myRating(tabId: String): Int? = backend.fetchMyRating(tabId)

    /** Null if they haven't written one or nobody is signed in */
    suspend fun myNote(tabId: String): String? = backend.fetchMyNote(tabId)

    /**
     * It's trimmed and capped at [MAX_NOTE_LENGTH] characters, and a blank note deletes it. Returns
     * the note as saved, or null if it was deleted.
     */
    suspend fun saveNote(tabId: String, text: String): String? {
        val note = normalizeNote(text)
        backend.saveMyNote(tabId, note ?: "")
        return note
    }

    /** Every unfinished tab saved on this device, last edited first; those from before their date was kept are last */
    val drafts: Flow<List<DraftSummary>> = dataAccess.observeDrafts()

    /** The [drafts] for the song with [songId] */
    fun observeDraftsOfSong(songId: String): Flow<List<DraftSummary>> = dataAccess.observeDraftsOfSong(songId)

    /** The editor the last edited draft of those saved for [editor] is under, for [draft]; null if there's none */
    suspend fun latestDraftEditor(editor: String): String? = dataAccess.getTabDraftEditors(editor).firstOrNull()

    /** Keeps [draft], as edited now, beside any others for its editor; returns the editor it's saved under, for [draft], [saveDraft] and [deleteDraft] */
    suspend fun saveAnotherDraft(draft: TabDraft): String = dataAccess.saveAnotherTabDraft(draft.copy(editedAt = clock.now().toEpochMilliseconds()))

    /** The unfinished tab saved on this device under [editor], or null if there's none */
    suspend fun draft(editor: String): TabDraft? = dataAccess.getTabDraft(editor)

    /** Keeps [draft], as edited now, replacing the one saved under its editor */
    suspend fun saveDraft(draft: TabDraft) = dataAccess.saveTabDraft(draft.copy(editedAt = clock.now().toEpochMilliseconds()))

    /** Replaces what's encoded in the draft saved under [editor], for a change the user didn't make: it doesn't count as edited */
    suspend fun updateDraft(editor: String, draft: String) = dataAccess.updateTabDraft(editor, draft)

    /** Deletes the draft saved under [editor] */
    suspend fun deleteDraft(editor: String) = dataAccess.deleteTabDraft(editor)

    /** Puts back [draft] as it was before [deleteDraft] */
    suspend fun restoreDraft(draft: TabDraft) = dataAccess.restoreTabDraft(draft)

    /** The font size and autoscroll position saved for the tab, or null if it has none */
    suspend fun tabSettings(tabId: String): TabSettings? = dataAccess.getTabSettings(tabId)

    /** The font size and autoscroll position of every tab that has one saved */
    suspend fun allTabSettings(): List<TabSettings> = dataAccess.getAllTabSettings()

    /** Saves the tab's font size */
    suspend fun saveFontSize(tabId: String, fontSizeSp: Float) = dataAccess.setTabFontSize(tabId, fontSizeSp)

    /** Saves the tab's autoscroll slider position */
    suspend fun saveAutoscrollPosition(tabId: String, sliderPosition: Float) = dataAccess.setTabAutoscrollPosition(tabId, sliderPosition)

    /** Pass an empty [query] to list an artist's songs */
    fun search(query: String, artistId: String?, types: Set<TabType> = TabType.DEFAULT_SEARCH_TYPES) = Search(query, artistId, types)

    /**
     * Each page's tabs are stored (without their content), so the song's versions can be shown
     * without downloading each one.
     */
    inner class Search internal constructor(private val query: String, private val artistId: String?, private val types: Set<TabType>) {
        /** The last page that had results, or 0 before the first */
        private var currentPage = 0

        /** Whether the server said the last page fetched was the last one */
        private var finished = false

        /** Whether the results came from a search that allows typos, since the query had no exact matches */
        var fuzzy: Boolean = false
            private set

        /** Returns an empty list once there are no more results. */
        suspend fun nextPage(): List<Tab> {
            if (finished) return listOf()
            // only move on once the page has arrived, so a page that failed or was cancelled
            // (e.g. timed out) is asked for again next time rather than skipped
            val page = currentPage + 1
            val results = fetchPage(page)
            currentPage = page
            return results
        }

        /** The tabs on [page], in order; empty past the last page */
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
            finished = !searchResult.hasMore
            if (page == 1) fuzzy = searchResult.fuzzy

            val songs = searchResult.getSongs()
            return if (songs.isEmpty()) {
                finished = true
                UsageMetrics.searchPageRequested(page, hasQuery, hasArtistFilter, UsageMetrics.SearchOutcome.NO_RESULTS, resultCount = 0)
                listOf()
            } else {
                val outcome = if (searchResult.fuzzy) UsageMetrics.SearchOutcome.FUZZY else UsageMetrics.SearchOutcome.RESULTS
                UsageMetrics.searchPageRequested(page, hasQuery, hasArtistFilter, outcome, songs.size)
                // store every version, so the song's versions can be shown without loading each one
                dataAccess.insertTabsIfMissing(searchResult.getAllTabs())

                AppLog.d(TAG, "Successful search, page $page.  Results: ${songs.size}")
                searchResult.getTabsInOrder()
            }
        }
    }

    /** Up to 7 downloaded songs matching [query], with the playlist entry each is in, if any */
    fun tabSuggestions(query: String): Flow<List<TabSuggestion>> = dataAccess.findMatchingSongs(query)

    /** The search suggestions stored for [query], or null until they're fetched with [refreshSearchSuggestions] */
    fun searchSuggestions(query: String): Flow<List<String>?> =
        dataAccess.getRawSearchSuggestions(suggestionKey(query)).map { stored -> stored?.suggestedSearches }

    /** Names of the downloaded songs or their artists, whichever [completion] is of, that it can be finished with; none if they may not fit what else is typed */
    fun savedNames(completion: SearchCompletion): Flow<List<String>> {
        if (completion.songsQuery != null) return flowOf(emptyList())
        val names = if (completion.scope == SearchScope.Artist) dataAccess.observeArtistNames() else dataAccess.observeSongNames()
        return names.map(completion::fitting).distinctUntilChanged()
    }

    /** Names from tabslite.com that [completion] can be finished with, the most popular first; none before anything is typed that says which */
    suspend fun findNames(completion: SearchCompletion): List<String> {
        val query = completion.songsQuery
        val names = when {
            query != null -> findSongs(query).sortedByDescending { it.votes }.map { if (completion.scope == SearchScope.Artist) it.artistName else it.songName }
            completion.typed.isEmpty() -> emptyList()
            else -> backend.searchSuggest(completion.typed, completion.scope)?.suggestedSearches.orEmpty()
        }
        return completion.fitting(names)
    }

    /** Counts an anonymous view of the song [songId] in the background, where the edition sends them */
    fun recordView(songId: String) {
        scope.launch {
            try {
                backend.recordTabView(songId)
            } catch (ex: CancellationException) {
                throw ex
            } catch (ex: Exception) {
                AppLog.w(TAG, "Couldn't record a view of song $songId", ex)
            }
        }
    }

    /** Fetches and stores the search suggestions for [query] */
    suspend fun refreshSearchSuggestions(query: String) {
        backend.searchSuggest(query)?.let { suggestions -> dataAccess.upsert(suggestions) }
    }

    /** The stored shapes in [tuning] of the chord named exactly [chord] */
    fun observeChordVariations(chord: String, tuning: ChordTuning): Flow<List<ChordVariation>> =
        dataAccess.observeChordVariations(chord, tuning.instrument, tuning.notes)

    /**
     * In the order of [chords], each under the name it has there even if its shapes are stored
     * under another spelling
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

    /** What [downloadChords] found for a chord */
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

    /** So each chord the server had no shapes for is only asked for once until the app restarts */
    private val missingChords = AtomicReference<Set<Pair<String, ChordTuning>>>(emptySet())
    /** The missing chords already reported, so each is reported once until the app restarts */
    private val reportedChords = AtomicReference<Set<Pair<String, ChordTuning>>>(emptySet())

    /**
     * For a chord the server has none of, which is reported, those of a simpler chord are stored
     * instead. [tabId] is the tab they're on, if any, which the reports name.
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

    /** Returns the ones that are stored now */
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

    /** Whether the server had no shapes for the chord in [tuning] when asked since the app started */
    private fun isMissing(name: String, tuning: ChordTuning): Boolean = (name to tuning) in missingChords.load()

    /** Logs and reports that the server has no shapes for the chord, once per chord and tuning */
    private fun reportMissing(name: String, tuning: ChordTuning, tabId: String?) {
        val reported = reportedChords.fetchAndUpdate { it + (name to tuning) }
        if ((name to tuning) in reported) return
        AppLog.w(TAG, "No chord shapes for $name on ${tuning.instrument} in ${tuning.notes} (tab $tabId)")
        if (!ChordLookup.isNoChord(name)) ChordFetchReports.notFound(name, tuning, tabId)
    }

    /** A tab of each song on the first page matching [query], of every kind; unlike [search], it isn't stored or counted as a search the user made */
    suspend fun findSongs(query: String): List<Tab> = backend.search(query, artistId = null, page = 1, types = TabType.entries.toSet()).getSongs()

    /** Tabs of songs named exactly [songName], also ones waiting for review, which search leaves out */
    suspend fun findSongsNamed(songName: String): List<Tab> = backend.fetchTabsBySongName(songName, allowPending = true)

    /** Creates a song on the server, or finds the one with the same name, artist and genre, and returns its ID */
    suspend fun createSong(song: SongRequestType): String = withWriteTimeout { backend.createSong(song) }

    /** The song with [songId] from the server, or null if there isn't one */
    suspend fun fetchSongDetails(songId: String): SongRequestType? = backend.fetchSongDetails(songId)

    /** @throws com.gbros.tabslite.utilities.NotFoundException if there's no such artist */
    suspend fun findArtistId(artistName: String): String = backend.fetchArtistId(artistName)

    /** Creates an artist named [artistName] on the server and returns its ID */
    suspend fun createArtist(artistName: String): String = withWriteTimeout { backend.createArtist(artistName) }

    /**
     * Runs [write] in the app's scope, since Firestore can't take a write back: when it arrives late, or after the
     * screen closed, what [write] does next (storing it) must still happen, or this device would show it as unsent.
     * @throws WriteQueuedException if the server hasn't answered in time; a failure after that is reported as [what]
     */
    private suspend fun <T> sendOwn(what: String, logMessage: String, write: suspend () -> T): T {
        val answer = CompletableDeferred<T>()
        val waiting = AtomicBoolean(true)
        scope.launch {
            try {
                answer.complete(write())
            } catch (ex: CancellationException) {
                answer.cancel(ex)
                throw ex
            } catch (ex: Exception) {
                answer.completeExceptionally(ex)
                if (!waiting.load()) ErrorReports.unexpected(TAG, logMessage, ex, what)
            }
        }
        return try {
            withQueuedWriteTimeout { answer.await() }
        } finally {
            waiting.store(false)
        }
    }

    /** Publishes what an admin submitted, and returns whether it's public now. If that fails, it waits for review like anyone's. */
    private suspend fun tryToPublish(tabId: String, isFix: Boolean): Boolean = try {
        backend.publishSubmission(tabId, isFix).also {
            UsageMetrics.submissionPublished(isFix, if (it) UsageMetrics.Outcome.SUCCESS else UsageMetrics.Outcome.PENDING)
        }
    } catch (ex: CancellationException) {
        throw ex
    } catch (ex: Exception) {
        ErrorReports.unexpected(TAG, "Couldn't publish ${if (isFix) "a fix to " else ""}tab $tabId", ex, "tab.publish", ErrorReports.tags("tab_id" to tabId))
        UsageMetrics.submissionPublished(isFix, if (ErrorReports.isExpected(ex)) UsageMetrics.Outcome.OFFLINE else UsageMetrics.Outcome.ERROR)
        false
    }

    /** Publishes an admin's own tab that's waiting for review, stores it as approved, and returns whether it is */
    private suspend fun publishTab(tabId: String): Boolean {
        if (!tryToPublish(tabId, isFix = false)) return false
        // everyone can read it now, so it isn't shared with anyone in particular
        changeStored(tabId) { it.copy(status = Tab.STATUS_APPROVED, readers = emptyList()) }
        return true
    }

    /**
     * [onSent] runs once the server has the tab, even if that's after this gave up waiting or the screen closed. A
     * admin's isn't reviewed: [publish] makes it public first, and it's approved in what's returned if that worked.
     * @throws WriteQueuedException if the server didn't answer in time. To send it again, use the ID [tab] was given,
     * which doesn't add it twice.
     */
    suspend fun createTab(tab: TabRequestType, isPrivate: Boolean, publish: Boolean = false, onSent: suspend (Tab) -> Unit = {}): Tab =
        sendOwn("tab.create_late", "Couldn't create a tab after waiting for the server") {
            val created = backend.createTab(tab, isPrivate)
            dataAccess.upsert(created)
            val published = publish && created.status == Tab.STATUS_PENDING && publishTab(created.tabId)
            (if (published) created.copy(status = Tab.STATUS_APPROVED) else created).also { onSent(it) }
        }

    /**
     * Changes the signed in user's own tab on the server and stores the change; [onSent] as for [createTab]. Returns, and
     * gives [onSent], whether it was published: with [publish], for an admin, unless it's private.
     * @throws WriteQueuedException if the server didn't answer in time
     */
    suspend fun updateOwnTab(update: TabEditRequestType, publish: Boolean = false, onSent: suspend (Boolean) -> Unit = {}): Boolean =
        sendOwn("tab.save_late", "Couldn't save changes to own tab ${update.tab_id} after waiting for the server") {
            val status = dataAccess.getTabs(listOf(update.tab_id)).firstOrNull()?.status
            val resubmit = status == Tab.STATUS_REJECTED
            val waits = resubmit || status == Tab.STATUS_PENDING
            backend.updateOwnTab(update, resubmit, forgetAnswer = waits)
            if (waits) dataAccess.deleteReviewResponse(update.tab_id)
            changeStored(update.tab_id) {
                it.copy(
                    status = if (resubmit) Tab.STATUS_PENDING else it.status,
                    content = update.content,
                    versionDescription = update.version_description,
                    difficulty = update.difficulty,
                    // a blank tuning marks a stored tab whose details aren't known (Tab.hasUnknownDetails), as TabRequestType.toTab avoids too
                    tuning = update.tuning.ifBlank { TabTuning.Standard.notes },
                    capo = update.capo,
                )
            }
            (publish && waits && publishTab(update.tab_id)).also { onSent(it) }
        }

    /**
     * Publishes an admin's own [tab], private or waiting for review, and stores it. False if that failed, so it waits for review.
     * @throws WriteQueuedException if the server didn't answer in time
     */
    suspend fun publishOwnTab(tab: Tab): Boolean {
        if (tab.status != Tab.STATUS_PENDING) setOwnTabStatus(tab, OwnTabStatus.Pending)
        return publishTab(tab.tabId)
    }

    /**
     * Changes the status of the user's own [tab] on the server and stores it; making it private adds its author to its readers.
     * @throws WriteQueuedException if the server didn't answer in time
     */
    suspend fun setOwnTabStatus(tab: Tab, status: OwnTabStatus) =
        sendOwn("tab.set_status_late", "Couldn't set tab ${tab.tabId} to ${status.serverName} after waiting for the server") {
            backend.setOwnTabStatus(tab.tabId, status)
            dataAccess.deleteReviewResponse(tab.tabId)
            changeStored(tab.tabId) {
                val readers = if (status == OwnTabStatus.Private) (it.readers + it.contributorUserId).distinct() else it.readers
                it.copy(status = status.serverName, readers = readers)
            }
        }

    /**
     * People it was shared with lose access; their copies go when they next open it. [onSent] as for [createTab].
     * @throws WriteQueuedException if the server didn't answer in time
     */
    suspend fun deleteOwnTab(tab: Tab, onSent: suspend () -> Unit = {}) =
        sendOwn("tab.delete_late", "Couldn't delete tab ${tab.tabId} after waiting for the server") {
            backend.deleteOwnTab(tab.tabId)
            dataAccess.deleteTab(tab.tabId)
            onSent()
        }

    /** Stores [change] to the tab with [tabId], if it's still stored: it may have been deleted while a write was on its way */
    private suspend fun changeStored(tabId: String, change: (Tab) -> Tab) {
        dataAccess.getTabs(listOf(tabId)).firstOrNull()?.let { dataAccess.upsert(change(it)) }
    }

    /**
     * Whoever opens it within [SharingRules.INVITE_LIFETIME] and signs in can read the tab.
     * @throws SharingException if the user can't invite people to it
     */
    suspend fun invite(tab: Tab, uid: String?, isPro: Boolean): String {
        if (uid == null) throw SharingException(SharingProblem.SignInNeeded, "Sign in to share tabs")
        if (!tab.isPrivate || uid !in tab.readers) throw SharingException(SharingProblem.NotShareable, "Tab ${tab.tabId} isn't private, or isn't shared with the user")
        if (!isPro) throw SharingException(SharingProblem.ProNeeded, "Inviting people needs Pro")
        val secret = SharingRules.newSecret()
        try {
            withWriteTimeout { backend.sharing.createTabInvite(tab.tabId, secret, SharingRules.newInvite(uid, clock.now().toEpochMilliseconds())) }
        } catch (ex: AccessDeniedException) {
            // taken down, no longer private, or no longer shared with the user
            throw SharingException(SharingProblem.NotShareable, "The server refused an invite to tab ${tab.tabId}", ex)
        }
        return SharingRules.inviteLink(SharingRules.Target.Tab, tab.tabId, secret)
    }

    /**
     * Does nothing more than store it if the user can already read it.
     * @throws SharingException if the invite can't be used
     * @throws WriteQueuedException if the server didn't answer in time; they've joined once it does
     */
    suspend fun join(tabId: String, secret: String, name: String, uid: String?): Tab {
        if (uid == null) throw SharingException(SharingProblem.SignInNeeded, "Sign in to join a tab")
        // already one of its readers, its author, or it's public
        fetchReadable(tabId)?.let { return it }

        val invite = backend.sharing.fetchTabInvite(tabId, secret)
        when (val check = SharingRules.checkInvite(invite, clock.now().toEpochMilliseconds())) {
            SharingRules.InviteCheck.Missing -> throw SharingException(SharingProblem.InviteNotWorking, "No such invite to tab $tabId")
            SharingRules.InviteCheck.Expired -> throw SharingException(SharingProblem.InviteExpired, "The invite to tab $tabId expired")
            is SharingRules.InviteCheck.Live -> try {
                withQueuedWriteTimeout { backend.sharing.joinTab(tabId, uid, SharingRules.accessDocument(uid, name, SharingRules.Via.Invite(secret, check.by))) }
            } catch (ex: AccessDeniedException) {
                throw SharingException(SharingProblem.InviteNotWorking, "The server refused joining tab $tabId", ex)
            }
        }
        return fetchReadable(tabId) ?: throw SharingException(SharingProblem.InviteNotWorking, "Tab $tabId isn't readable after joining")
    }

    /** As the server says; stores the tab if so */
    suspend fun canRead(tabId: String): Boolean = fetchReadable(tabId) != null

    /** The tab from the server, stored, if the user can read it; null if they can't */
    private suspend fun fetchReadable(tabId: String): Tab? = try {
        store(backend.fetchTab(tabId))
    } catch (ex: NotFoundException) {
        null
    }

    /**
     * Its content is forgotten once the server has taken the user off its readers. [onSent] as for [createTab].
     * @throws WriteQueuedException if the server didn't answer in time
     */
    suspend fun leave(tab: Tab, uid: String, onSent: suspend () -> Unit = {}) =
        sendOwn("access.remove_late", "Couldn't leave tab ${tab.tabId} after waiting for the server") {
            backend.sharing.removeTabReader(tab.tabId, uid)
            changeStored(tab.tabId) { it.copy(content = "", readers = it.readers - uid, sharedVia = emptyList()) }
            onSent()
        }

    /** Who [tab] is shared with, as the server has it now: its readers other than its author */
    suspend fun peopleWithAccess(tab: Tab): List<SharingRules.Access> {
        val fresh = backend.fetchTab(tab.tabId).also { dataAccess.upsert(it) }
        return SharingRules.peopleWithAccess(fresh.readers, backend.sharing.fetchTabAccess(tab.tabId), fresh.contributorUserId)
    }

    /** Invite links that still work could let someone removed come back */
    suspend fun hasLiveInvites(tab: Tab): Boolean = backend.sharing.hasLiveTabInvites(tab.tabId, clock.now().toEpochMilliseconds())

    /**
     * Cancels the tab's invite links that still work. A timeout is a failure to try again, as only the invites read so far
     * are cancelled then.
     */
    suspend fun cancelInviteLinks(tab: Tab) = withWriteTimeout { backend.sharing.cancelTabInvites(tab.tabId, clock.now().toEpochMilliseconds()) }

    /**
     * Invite links they made to it are cancelled first, so they can't use one to come back.
     * @throws WriteQueuedException if the links are cancelled but the server didn't answer in time about removing them
     */
    suspend fun removeReader(tab: Tab, readerUid: String) {
        // not queued: if this times out, removing them below is never sent
        withWriteTimeout { backend.sharing.cancelTabInvitesBy(tab.tabId, readerUid) }
        sendOwn("access.remove_late", "Couldn't remove someone from tab ${tab.tabId} after waiting for the server") {
            backend.sharing.removeTabReader(tab.tabId, readerUid)
            changeStored(tab.tabId) { it.copy(readers = it.readers - readerUid) }
        }
    }

    /**
     * Submits [edit] as the suggested fix of the signed in user [uid] to its tab, and stores it so the tab shows it to
     * them; [onSent] as for [createTab]. Returns, and gives [onSent], whether it was published: with [publish], for a
     * admin, when it's in the stored tab instead.
     * @throws WriteQueuedException if the server didn't answer in time; it's stored then too, as it's still on its way
     */
    suspend fun submitEdit(edit: TabEditRequestType, uid: String, publish: Boolean = false, onSent: suspend (Boolean) -> Unit = {}): Boolean = try {
        sendOwn("tab.submit_fix_late", "Couldn't submit a fix to tab ${edit.tab_id} after waiting for the server") {
            backend.submitTabEdit(edit)
            dataAccess.saveSuggestedFix(SuggestedFix(edit, uid))
            dataAccess.deleteReviewResponse(edit.tab_id)
            val published = publish && tryToPublish(edit.tab_id, isFix = true)
            if (published) {
                changeStored(edit.tab_id) {
                    it.copy(
                        content = edit.content,
                        versionDescription = edit.version_description,
                        difficulty = edit.difficulty,
                        tuning = edit.tuning.ifBlank { TabTuning.Standard.notes },
                        capo = edit.capo,
                    )
                }
                // only now, so the tab never shows as it was before the fix
                dataAccess.deleteSuggestedFix(edit.tab_id, uid, edit.content)
            }
            onSent(published)
            published
        }
    } catch (ex: WriteQueuedException) {
        dataAccess.saveSuggestedFix(SuggestedFix(edit, uid))
        throw ex
    }

    /** The fix [uid] suggested to the tab that's waiting for review, as stored here, or null */
    fun observeSuggestedFix(tabId: String, uid: String): Flow<SuggestedFix?> = dataAccess.observeSuggestedFix(tabId, uid)

    /** The signed in user's suggested fix to the tab, or null if there isn't one or nobody is signed in */
    suspend fun fetchMyEdit(tabId: String): TabEditRequestType? = backend.fetchMyTabEdit(tabId)

    /** Uploads what a chord following calibration found as a new report, to improve the defaults; signed in only, and nothing in foss */
    suspend fun reportChordFollowCalibration(report: ChordFollowCalibrationReport) =
        withWriteTimeout { backend.addChordFollowCalibration(report) }

    /**
     * Uploads how a stretch of chord following went, in the app's scope so closing the tab doesn't cancel it: [build]
     * returns the report, or null if there's nothing worth sending. Signed in only; a failure only means it's not sent.
     */
    fun reportChordFollowSession(build: suspend () -> ChordFollowSessionReport?) {
        scope.launch {
            try {
                val report = build() ?: return@launch
                withWriteTimeout { backend.addChordFollowSession(report) }
            } catch (ex: CancellationException) {
                throw ex
            } catch (ex: Exception) {
                ErrorReports.unexpected(TAG, "Couldn't upload a chord following session", ex, what = "tab.chord_follow.session_upload")
            }
        }
    }

    /** Recordings waiting for a connection that isn't metered, oldest first; at most [MAX_PENDING_RECORDINGS] */
    private val pendingRecordings = mutableListOf<ChordFollowRecording>()

    /** Guards [pendingRecordings], and makes uploads run one at a time */
    private val recordingsLock = Mutex()

    /** Whether the uploads waiting for a connection that isn't metered have been started */
    private val recordingUploadsStarted = AtomicBoolean(false)

    /** Whether to record the chord following session starting now frame by frame, as the remote setting's share picks */
    fun shouldRecordChordFollowing(): Boolean = random.nextDouble() * 100 < remoteSettings.chordFollowRecordingPercent

    /**
     * Uploads [recording] in the background once the device is on a connection that isn't metered, as long as the app
     * runs; signed in only. Only the latest [MAX_PENDING_RECORDINGS] wait, since each is up to about half a megabyte.
     */
    suspend fun queueChordFollowRecording(recording: ChordFollowRecording) {
        recordingsLock.withLock {
            pendingRecordings += recording
            while (pendingRecordings.size > MAX_PENDING_RECORDINGS) pendingRecordings.removeAt(0)
        }
        if (recordingUploadsStarted.compareAndSet(expectedValue = false, newValue = true)) {
            scope.launch { network.unmetered.collect { if (it) uploadRecordings() } }
        } else if (network.unmetered.value) {
            scope.launch { uploadRecordings() }
        }
    }

    /** Uploads the recordings waiting, oldest first, stopping at the first failure so they're tried again later */
    private suspend fun uploadRecordings() = recordingsLock.withLock {
        while (pendingRecordings.isNotEmpty() && network.unmetered.value) {
            try {
                val name = secureRandomBytes(16).toHexString() + "." + ChordFollowRecording.FILE_EXTENSION
                withWriteTimeout { recordingStore.upload(name, pendingRecordings.first().toFile()) }
                pendingRecordings.removeAt(0)
            } catch (ex: CancellationException) {
                throw ex
            } catch (ex: AccessDeniedException) {
                // signed out since it was recorded: it would be refused every time
                AppLog.w(TAG, "A chord following recording was refused, so it's dropped: ${ex.message}")
                pendingRecordings.removeAt(0)
            } catch (ex: Exception) {
                ErrorReports.unexpected(TAG, "Couldn't upload a chord following recording", ex, what = "tab.chord_follow.recording_upload")
                break
            }
        }
    }

    companion object {
        /** How long opening the user's own unapproved tab waits for its latest version, in milliseconds */
        private const val OWN_TAB_RECHECK_TIMEOUT_MS = 5_000L

        /** At most this many recordings wait to be uploaded */
        const val MAX_PENDING_RECORDINGS = 3

        /** How many simpler chords to look for in place of one with no shapes */
        private const val MAX_SIMPLER_CHORDS = 3

        /** What search suggestions are fetched and stored for: [query] trimmed, in lowercase, with single spaces */
        fun suggestionKey(query: String) = query.trim().lowercase().replace(WHITESPACE, " ").take(MAX_SUGGESTION_QUERY_LENGTH)

        /** Those of [shown] that contain [query], ignoring case, to show until [query]'s own suggestions arrive */
        fun matchingSuggestions(shown: List<String>, query: String): List<String> =
            shown.filter { suggestion -> suggestion.contains(other = query.trim(), ignoreCase = true) }

        /** The longest query search suggestions are fetched for; longer ones are cut, as no name is that long */
        private const val MAX_SUGGESTION_QUERY_LENGTH = 100

        /** Runs of whitespace, which a suggestion query treats as one space */
        private val WHITESPACE = Regex("\\s+")

        /** The longest note the server accepts (firestore.rules in tabslite-backend; web/src/model/note.ts) */
        const val MAX_NOTE_LENGTH = 2000

        /** [text] trimmed and capped at [MAX_NOTE_LENGTH] characters, or null if it's blank */
        fun normalizeNote(text: String): String? = text.trim().take(MAX_NOTE_LENGTH).trimEnd().ifEmpty { null }
    }
}
