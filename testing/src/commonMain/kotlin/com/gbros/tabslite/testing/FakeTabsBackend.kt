package com.gbros.tabslite.testing

import kotlin.time.Clock
import kotlin.concurrent.Volatile
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

import com.gbros.tabslite.utilities.NotFoundException
import com.gbros.tabslite.audio.ChordFollowCalibrationReport
import com.gbros.tabslite.audio.ChordFollowSessionReport
import com.gbros.tabslite.data.SearchSuggestions
import com.gbros.tabslite.data.filter.SearchScope
import com.gbros.tabslite.data.filter.SearchText
import com.gbros.tabslite.data.TabRepository
import com.gbros.tabslite.data.chord.ChordTuning
import com.gbros.tabslite.data.chord.ChordVariation
import com.gbros.tabslite.data.chord.Instrument
import com.gbros.tabslite.data.servertypes.SearchRequestType
import com.gbros.tabslite.data.servertypes.SongRequestType
import com.gbros.tabslite.data.servertypes.TabEditRequestType
import com.gbros.tabslite.data.servertypes.TabRequestType
import com.gbros.tabslite.data.tab.ReviewResponse
import com.gbros.tabslite.data.tab.Tab
import com.gbros.tabslite.data.tab.TabTuning
import com.gbros.tabslite.data.tab.TabType
import com.gbros.tabslite.data.tab.tabType
import com.gbros.tabslite.utilities.OwnTabStatus
import com.gbros.tabslite.utilities.RatingResult
import com.gbros.tabslite.utilities.TabSharingBackend
import com.gbros.tabslite.utilities.TabsBackend
import com.gbros.tabslite.utilities.AccessDeniedException
import com.gbros.tabslite.data.sync.SharingRules
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first

/**
 * An in-memory stand-in for the internet: put songs, tabs and chords online with [addTab] and [addChord], and break the network with [failure].
 * It behaves like the real servers rather than recording calls: tests check what the user sees, not what was requested.
 */
class FakeTabsBackend :
    TabsBackend,
    TabSharingBackend {

    override val sharing: TabSharingBackend get() = this

    /**
     * Ways the network can go wrong. While [failure] is set, every request fails this way.
     */
    enum class Failure {
        /** The device has no internet connection */
        Offline,

        /** The server never answers; requests hang until whoever made them gives up */
        Timeout,

        /** The server does what it's asked, but its answer never arrives */
        AnswerLost,

        /** Requests wait, as Firestore's writes do offline, and are answered once [failure] is changed */
        Late,

        /** The server says the requested content doesn't exist */
        NotFound,

        /** The server won't return the content for legal reasons (HTTP 451) */
        UnavailableForLegalReasons,

        /** Something nobody planned for, e.g. a malformed response */
        Unexpected,
    }

    /**
     * How requests fail, or null for a working network
     */
    var failure: Failure?
        get() = failures.value
        set(value) {
            failures.value = value
        }

    /** What [failure] is, for requests waiting for it to change */
    private val failures = MutableStateFlow<Failure?>(null)

    private val tabs = linkedMapOf<String, Tab>()
    private val takenDown = mutableSetOf<String>()  // tab IDs search lists but Firestore doesn't have
    private val songs = linkedMapOf<String, SongRequestType>()
    private val artists = linkedMapOf<String, String>()  // artist ID to name
    private val artistCreators = mutableMapOf<String, String>()  // artist ID to the uid that submitted it
    private val chords = mutableMapOf<Pair<String, ChordTuning>, MutableList<ChordVariation>>()
    private val suggestionsByQuery = mutableMapOf<String, List<String>>()
    private val typoCorrections = mutableMapOf<String, String>()  // typo to the query its typo-tolerant search finds
    private val ratings = mutableMapOf<Pair<String, String>, Int>()  // (user ID, tab ID) to stars
    private val reviewPrompted = mutableSetOf<String>()  // user IDs the server told to ask for a store review
    private val notes = mutableMapOf<Pair<String, String>, String>()  // (user ID, tab ID) to note
    private val edits = mutableMapOf<Pair<String, String>, TabEditRequestType>()  // (user ID, tab ID) to suggested fix
    private val responses = mutableMapOf<Pair<String, String>, ReviewResponse>()  // (user ID, tab ID) to the moderators' answer
    private var reviewCount = 0L

    /**
     * The user the server sees as signed in, or null if nobody is. Set by [TestApp.signIn].
     */
    @Volatile
    var signedInUid: String? = null

    /** The accounts whose submissions are published without review, and who can read everyone's private and taken-down tabs, as the backend checks ([FakeAccountServer.makeAdmin] tells the app) */
    val admins = mutableSetOf<String>()

    /**
     * Tab IDs in Popular order. Defaults to every tab, most votes first.
     */
    var topTabIds: List<String>? = null

    /** Tab IDs in Newly added order, or null for a server that doesn't have that list yet */
    var newlyAddedTabIds: List<String>? = emptyList()

    /** Songs per page of Popular and Newly added; 50 like the real server unless a test needs short pages */
    var topTabsPageSize: Int = 50

    /**
     * Songs per page of search results; [SEARCH_PAGE_SIZE] like the real server unless a test needs short pages
     */
    var searchPageSize: Int = SEARCH_PAGE_SIZE

    /**
     * The song IDs whose views the app counted, oldest first
     */
    val viewedSongIds = mutableListOf<String>()

    /**
     * The chords each request for shapes asked for, oldest first
     */
    val chordRequests = mutableListOf<List<String>>()

    private var nextId = 1000

    //#region putting content online

    /**
     * Put a tab online. Tabs of the same song (same [songName] and [artistName]) are versions of one
     * song.
     *
     * @param [type] the document's `type`: a form ("Chords", "Tabs") or an old combined name ("Ukulele Chords")
     * @param [instrument] the document's `instrument`, empty when it has none (guitar)
     * @param [author] the uid of the account that wrote it, or "0" for none
     *
     * @return The tab as it exists online
     */
    @Synchronized
    fun addTab(
        songName: String,
        artistName: String = "Test Artist",
        content: String = "[Verse]\n[ch]G[/ch] Some lyrics",
        version: Int = 1,
        votes: Int = 0,
        rating: Double = 0.0,
        capo: Int = 0,
        tuning: String = "E A D G B E",
        difficulty: String = "novice",
        tonalityName: String = "",
        type: String = "Chords",
        instrument: String = "",
        status: String = "approved",
        versionDescription: String = "",
        author: String = "0",
    ): Tab {
        val artistId = artists.entries.firstOrNull { it.value == artistName }?.key
            ?: "7567-${nextId++}".also { artists[it] = artistName }
        val song = songs.values.firstOrNull { it.song_name == songName && it.artist_name == artistName }
            ?: SongRequestType(song_id = "7567-${nextId++}", song_name = songName, artist_name = artistName, artist_id = artistId, status = "approved")
                .also { songs[it.song_id] = it }

        val tab = Tab(
            tabId = "7567-${nextId++}",  // ultimate-guitar.com style IDs, so search results can refer to it
            songId = song.song_id,
            songName = songName,
            artistName = artistName,
            artistId = artistId,
            // as the app reads it from either shape of document
            type = TabType.split(type, instrument).first,
            instrument = TabType.split(type, instrument).second.orEmpty(),
            version = version,
            votes = votes,
            rating = rating,
            status = status,
            tonalityName = tonalityName,
            difficulty = difficulty,
            tuning = tuning,
            capo = capo,
            content = content,
            versionDescription = versionDescription,
            contributorUserId = author,
        )
        tabs[tab.tabId] = tab
        return tab
    }

    /** Put [online] online in place of every tab there is, with their IDs, songs and artists as they are; songs without a tab stay */
    @Synchronized
    fun replaceTabs(online: List<Tab>) {
        tabs.clear()
        for (tab in online) {
            tabs[tab.tabId] = tab
            artists[tab.artistId] = tab.artistName
            songs.getOrPut(tab.songId) {
                SongRequestType(song_id = tab.songId, song_name = tab.songName, artist_name = tab.artistName, artist_id = tab.artistId, status = "approved")
            }
        }
    }

    /**
     * Put a private tab online, written in the app by the user with [author] and readable only by
     * [readers] (the author always among them)
     *
     * @return The tab as it exists online
     */
    @Synchronized
    fun addPrivateTab(
        songName: String,
        author: String,
        readers: List<String> = listOf(author),
        artistName: String = "Test Artist",
        content: String = "[Verse]\n[ch]G[/ch] Some private lyrics",
    ): Tab {
        val online = addTab(songName = songName, artistName = artistName, content = content, status = Tab.STATUS_PRIVATE)
        tabs.remove(online.tabId)
        val tab = online.copy(tabId = "fake-tab-${nextId++}", contributorUserId = author, contributorUserName = "", readers = (listOf(author) + readers).distinct())
        tabs[tab.tabId] = tab
        return tab
    }

    /**
     * Stop sharing the private tab with [tabId] with the user with [uid], as its author can
     */
    @Synchronized
    fun removeReader(tabId: String, uid: String) {
        val tab = tabs.getValue(tabId)
        tabs[tabId] = tab.copy(readers = tab.readers - uid)
        Unit
    }

    /** Say that [person], who can read the private tab with [tabId], joined it like this */
    @Synchronized
    fun putAccess(tabId: String, person: SharingRules.Access) {
        tabAccess[tabId to person.uid] = mapOf("uid" to person.uid, "name" to person.name, "joinedAt" to person.joinedAtMs, "playlist" to person.playlist)
    }

    /** Put [invite] to the private tab with [tabId] online, for whoever has its [secret] */
    @Synchronized
    fun putInvite(tabId: String, secret: String, invite: SharingRules.Invite) {
        invites[tabId to secret] = invite
    }

    /**
     * The tab with [tabId] as it exists online, or null if there's none
     */
    @Synchronized
    fun tab(tabId: String): Tab? = tabs[tabId]

    /** An admin sets the status of the tab with [tabId], such as `approved` or `rejected`, without telling its author why (as before they could) */
    @Synchronized
    fun review(tabId: String, status: String) {
        tabs[tabId] = tabs.getValue(tabId).copy(status = status)
    }

    /** [uid] suggests a fix to the tab with [tabId], changing its content to [content], on the website or another device */
    @Synchronized
    fun suggestElsewhere(tabId: String, uid: String, content: String) {
        edits[uid to tabId] = TabEditRequestType(tab_id = tabId, content = content)
    }

    /** Moderators approve the tab with [tabId], or decline it for [declinedFor], and tell its author */
    @Synchronized
    fun answerTab(tabId: String, declinedFor: String? = null) {
        review(tabId, if (declinedFor == null) Tab.STATUS_APPROVED else Tab.STATUS_REJECTED)
        respondTo(tabs.getValue(tabId).contributorUserId, tabId, isFix = false, declinedFor, fix = null)
    }

    /** Moderators approve the fix [uid] suggested to the tab with [tabId], or decline it for [declinedFor], and tell them */
    @Synchronized
    fun answerFix(tabId: String, uid: String, declinedFor: String? = null) {
        val fix = edits.remove(uid to tabId) ?: error("$uid suggested no fix to $tabId")
        if (declinedFor == null) replaceContent(tabId, fix.content)
        respondTo(uid, tabId, isFix = true, declinedFor, fix = fix.takeIf { declinedFor != null })
    }

    /** The review of [uid]'s own tab with [tabId], or of their fix to it, is left to a person, and they're told it takes longer */
    @Synchronized
    fun escalate(tabId: String, uid: String) {
        val tab = tabs.getValue(tabId)
        responses[uid to tabId] = ReviewResponse(
            tabId = tabId, accountUid = uid, isFix = (uid to tabId) in edits, isApproved = false, isEscalated = true,
            reviewedAt = ++reviewCount, isRead = true, songName = tab.songName, artistName = tab.artistName,
        )
    }

    /** Stores the moderators' answer to [uid], as submitReview in the backend does */
    private fun respondTo(uid: String, tabId: String, isFix: Boolean, declinedFor: String?, fix: TabEditRequestType?) {
        val tab = tabs.getValue(tabId)
        responses[uid to tabId] = ReviewResponse(
            tabId = tabId, accountUid = uid, isFix = isFix, isApproved = declinedFor == null, reason = declinedFor.orEmpty(),
            reviewedAt = ++reviewCount, songName = tab.songName, artistName = tab.artistName, fix = fix,
        )
    }

    /** Makes [answers] the moderators' only ones, to the accounts they name. Returns whether that changed any. */
    @Synchronized
    fun replaceReviewResponses(answers: List<ReviewResponse>): Boolean {
        val replacing = answers.associateBy { it.accountUid to it.tabId }
        if (responses == replacing) return false
        responses.clear()
        responses += replacing
        return true
    }

    /** The moderators' answer to [uid] about the tab with [tabId] as it is online, or null */
    @Synchronized
    fun responseTo(uid: String, tabId: String): ReviewResponse? = responses[uid to tabId]

    /**
     * The tab's content changes on the server, as when someone's suggested fix is approved
     */
    fun replaceContent(tabId: String, content: String) {
        tabs[tabId] = tabs.getValue(tabId).copy(content = content)
    }

    /**
     * Take a tab down, as at a copyright holder's request: search still lists it, but its content
     * can't be downloaded any more.
     */
    @Synchronized
    fun takeDown(tabId: String) {
        takenDown += tabId
    }

    /**
     * Put a chord fingering online.
     *
     * @param [frets] the fret held on each string, string 1 (the highest) first like the real data;
     * -1 for a muted string, 0 for open
     * @param [tuning] the instrument and tuning the fingering is for, standard guitar by default
     */
    @Synchronized
    fun addChord(chord: String, frets: List<Int>, tuning: ChordTuning = ChordTuning.standard(Instrument.Guitar)!!) {
        val variations = chords.getOrPut(chord to tuning) { mutableListOf() }
        val variation = TabRequestType.ChordInfo.VarInfo(
            id = "$chord-${tuning.instrument.name}-${variations.size}",
            frets = frets,
            fingers = frets.map { if (it > 0) 1 else 0 },
        ).toChordVariation(chord, tuning)
        variations.add(variation)
    }

    /** Puts [variation] online, as a shape of its chord in its tuning */
    @Synchronized
    fun addChord(variation: ChordVariation) {
        val tuning = ChordTuning.forInstrument(variation.instrument).first { it.notes == variation.tuning }
        chords.getOrPut(variation.chordId to tuning) { mutableListOf() }.add(variation)
    }

    /**
     * Set the search suggestions offered for [query] (in any case). Without this, suggestions are the
     * names of songs containing the query.
     */
    @Synchronized
    fun setSearchSuggestions(query: String, suggestions: List<String>) {
        suggestionsByQuery[TabRepository.suggestionKey(query)] = suggestions
    }

    /**
     * When a search for [typo] has no exact matches, its typo-tolerant retry finds what a search for
     * [query] would, as tabslite.com's search does for a misspelling
     */
    @Synchronized
    fun setTypoCorrection(typo: String, query: String) {
        typoCorrections[typo] = query
    }

    /**
     * Whether a song with this name exists online (for example, after the user created one)
     */
    @Synchronized
    fun hasSong(songName: String): Boolean = songs.values.any { it.song_name == songName }

    /**
     * The tabs of the song named [songName] that exist online (for example, after the user submitted one)
     */
    @Synchronized
    fun tabsOf(songName: String): List<Tab> = tabs.values.filter { it.songName == songName }

    /**
     * The suggested fixes to the tab with [tabId] waiting for review, by user ID
     */
    @Synchronized
    fun editsOf(tabId: String): Map<String, TabEditRequestType> =
        edits.filterKeys { (_, editedTabId) -> editedTabId == tabId }.mapKeys { (key, _) -> key.first }

    /**
     * Who submitted the song named [songName], as its `created_by`
     */
    @Synchronized
    fun songCreator(songName: String): String? = songs.values.firstOrNull { it.song_name == songName }?.created_by

    /**
     * Who submitted the artist named [artistName], or null if it wasn't submitted from the app
     */
    @Synchronized
    fun artistCreator(artistName: String): String? = artists.entries.firstOrNull { it.value == artistName }?.key?.let { artistCreators[it] }

    //#endregion

    //#region TabsBackend

    override suspend fun search(title: String, artistId: String?, page: Int, types: Set<TabType>): SearchRequestType = respond {
        val exact = matchingSongs(title, artistId, types)
        val correction = typoCorrections[title]
        val (songs, fuzzy) = if (exact.isEmpty() && correction != null) matchingSongs(correction, artistId, types) to true else exact to false
        val pageOfSongs = songs.drop((page - 1) * searchPageSize).take(searchPageSize)
        SearchRequestType(
            // like the real server: each song's versions together, most voted first, without content
            tabs = pageOfSongs.flatMap { versions -> versions.map { it.copy(content = "", versionsCount = versions.size) } },
            hasMore = songs.size > page * searchPageSize,
            fuzzy = fuzzy,
        )
    }

    /** The versions of [types] of each song whose name contains [title], song by song, each song's most voted first */
    private fun matchingSongs(title: String, artistId: String?, types: Set<TabType>): List<List<Tab>> {
        val syntax = SearchText.parse(title)
        return tabs.values
            .filter { tab ->
                tab.status == "approved" &&
                    tab.tabType in types &&
                    (if (syntax.hasSyntax) syntax.matches(tab.songName, tab.artistName) { tab.content } else tab.songName.contains(title, ignoreCase = true)) &&
                    (artistId.isNullOrBlank() || artistId == "0" || tab.artistId == artistId)
            }
            .groupBy { it.songId }
            .values
            .map { versions -> versions.sortedByDescending { it.votes } }
    }

    /** Every query search suggestions were asked for, in order */
    val suggestionRequests = mutableListOf<String>()

    override suspend fun searchSuggest(query: String, scope: SearchScope?): SearchSuggestions? = respond {
        suggestionRequests += query
        val key = TabRepository.suggestionKey(query)
        if (key.isBlank()) return@respond null
        val suggestions = suggestionsByQuery[key]
            ?: songs.values.map { if (scope == SearchScope.Artist) it.artist_name else it.song_name }.filter { it.contains(key, ignoreCase = true) }.distinct().take(SUGGESTIONS_PER_QUERY)
        SearchSuggestions(key, suggestions)
    }

    /** How many of the next [fetchTabs] can't reach the server, while others at the same time can */
    var unreachableTabFetches = 0

    /** The IDs of every tab [fetchTabs] was asked for, in order */
    val fetchedTabIds = mutableListOf<String>()

    override suspend fun fetchTabs(tabIds: List<String>): List<Tab> = respond {
        fetchedTabIds += tabIds
        if (unreachableTabFetches > 0) {
            unreachableTabFetches--
            throw TabsBackend.NoInternetException("Fake network lost this request")
        }
        // like BridgedTabsBackend: the signed-in query has three disjunctions per tab, and Firestore allows 30
        if (tabIds.size > TabsBackend.MAX_TABS_PER_FETCH) throw IllegalArgumentException("Fake server: too many disjunctions")
        // like firestore.rules: public tabs, and private ones that list the signed-in user as a reader
        val found = tabIds.filter { it !in takenDown }.mapNotNull { tabs[it] }.filter { it.isReadableBy(signedInUid) }
        if (found.isEmpty()) throw NotFoundException("Tabs (${tabIds.joinToString()}) not found")
        found
    }

    override suspend fun fetchTabAsAdmin(tabId: String): Tab = respond {
        tabs[tabId]?.takeIf { signedInUid in admins && it.status in setOf(STATUS_TAKEDOWN, Tab.STATUS_PRIVATE) } ?: throw NotFoundException("Tab $tabId not found")
    }

    override suspend fun fetchHiddenTabsBySongId(songId: String): List<Tab> = respond {
        if (signedInUid !in admins) emptyList() else tabs.values.filter { it.songId == songId && it.status in setOf(STATUS_TAKEDOWN, Tab.STATUS_PRIVATE) }
    }

    override suspend fun fetchTopTabs(page: Int): SearchRequestType = respond {
        songList(topTabIds ?: tabs.values.filter { !it.isPrivate }.sortedByDescending { it.votes }.distinctBy { it.songId }.map { it.tabId }, page)
    }

    override suspend fun fetchNewlyAddedTabs(page: Int): SearchRequestType = respond {
        songList(newlyAddedTabIds ?: throw NotFoundException("tabslite.com has no /new"), page)
    }

    /** Page [page] of the tabs [ids], without their content, like the real server's lists */
    private fun songList(ids: List<String>, page: Int): SearchRequestType {
        val rest = ids.mapNotNull { tabs[it]?.copy(content = "") }.drop((page - 1) * topTabsPageSize)
        return SearchRequestType(rest.take(topTabsPageSize), hasMore = rest.size > topTabsPageSize)
    }

    // like the real one, it never fails, and a view sent while offline still arrives later
    override suspend fun recordTabView(songId: String) = recordView(songId)

    /** Counts a view of [songId] */
    @Synchronized
    private fun recordView(songId: String) {
        viewedSongIds.add(songId)
    }

    override suspend fun flushTabViews() = Unit

    override suspend fun fetchTabsBySongId(songId: String): List<Tab> = respond {
        tabs.values
            .filter { it.songId == songId && it.status == "approved" && it.content.isNotBlank() && it.tabId !in takenDown }
    }

    override suspend fun fetchTabsBySongName(songName: String, allowPending: Boolean): List<Tab> = respond {
        val allowedStatuses = if (allowPending) setOf("approved", "pending") else setOf("approved")
        tabs.values
            .filter { it.songName == songName && it.status in allowedStatuses && it.content.isNotBlank() && it.tabId !in takenDown }
    }

    override suspend fun fetchChordVariations(chordIds: List<String>, tuning: ChordTuning, tabId: String?): Map<String, List<ChordVariation>> = respond {
        chordRequests += chordIds
        chordIds.distinct().associateWith { chord -> chords[chord to tuning]?.toList().orEmpty() }
    }

    override suspend fun createSong(song: SongRequestType): String = respond {
        val uid = submitter()
        val existing = songs.values.firstOrNull {
            it.song_name == song.song_name && it.artist_name == song.artist_name &&
                it.artist_id == song.artist_id && it.song_genre == song.song_genre
        }
        existing?.song_id ?: "fake-song-${nextId++}".also { id -> songs[id] = song.copy(song_id = id, created_by = uid) }
    }

    override suspend fun fetchSongDetails(songId: String): SongRequestType? = respond {
        songs[songId]?.copy()
    }

    override suspend fun createTab(tab: TabRequestType, isPrivate: Boolean): Tab = respond {
        val uid = submitter()
        // like creatableTabTypes and tuningFits in firestore.rules
        require(tab.type in listOf("Chords", "Tabs")) { "Type ${tab.type} not allowed" }
        require(tuningFits(tab.type, tab.instrument, tab.tuning)) { "Tuning ${tab.tuning} doesn't fit ${tab.type} ${tab.instrument}" }
        tab.contributor = TabRequestType.ContributorInfo(user_id = uid, username = "")
        // like firestore.rules: a private tab starts readable by its author only; a pending one has no readers
        tab.status = if (isPrivate) Tab.STATUS_PRIVATE else Tab.STATUS_PENDING
        tab.readers = if (isPrivate) listOf(uid) else emptyList()
        val song = songs[tab.song_id] ?: throw NotFoundException("Song ${tab.song_id} not found")
        tab.artist_id = song.artist_id
        tab.artist_name = song.artist_name
        tab.song_genre = song.song_genre
        tab.song_name = song.song_name
        tab.date = Clock.System.now().toEpochMilliseconds()
        // sent again after its answer was lost: the same tab, brought up to date
        if (tab.id.isEmpty()) tab.id = "fake-tab-${nextId++}"
        val created = tab.toTab()
        tabs[created.tabId] = created
        created
    }

    override suspend fun updateOwnTab(update: TabEditRequestType, resubmit: Boolean, forgetAnswer: Boolean): Unit = respond {
        // like firestore.rules: only the author, while the tab is private or pending, or to submit a declined one again
        val tab = ownEditableTab(update.tab_id)
        if (tab.status == Tab.STATUS_REJECTED && !resubmit) throw IllegalStateException("Fake server: permission-denied")
        if (update.content.isEmpty()) throw IllegalStateException("Fake server: permission-denied")
        if (!tuningFits(tab.type, tab.instrument, update.tuning) && update.tuning != tab.tuning) throw IllegalStateException("Fake server: permission-denied")
        tabs[tab.tabId] = tab.copy(
            content = update.content,
            versionDescription = update.version_description,
            difficulty = update.difficulty,
            tuning = update.tuning.ifBlank { TabTuning.Standard.notes },
            capo = update.capo,
            status = if (resubmit) Tab.STATUS_PENDING else tab.status,
        )
        if (forgetAnswer) responses.remove(submitter() to tab.tabId)
        Unit
    }

    override suspend fun publishSubmission(tabId: String, isFix: Boolean): Boolean = respond {
        // like publishAs in the backend's adminReviews.ts
        val uid = submitter()
        if (uid !in admins) deny()
        val tab = tabs[tabId] ?: throw NotFoundException("Fake server: tab $tabId not found")
        if (isFix) {
            val fix = edits[uid to tabId] ?: throw NotFoundException("Fake server: no fix to $tabId")
            if (tab.status == Tab.STATUS_PENDING) return@respond false
            tabs[tabId] = tab.copy(content = fix.content, versionDescription = fix.version_description, difficulty = fix.difficulty, tuning = fix.tuning, capo = fix.capo)
            edits.remove(uid to tabId)
        } else {
            if (!tab.isWrittenBy(uid)) deny()
            if (tab.status != Tab.STATUS_APPROVED) {
                if (tab.status != Tab.STATUS_PENDING) throw IllegalStateException("Fake server: tab $tabId is ${tab.status}, not pending")
                tabs[tabId] = tab.copy(status = Tab.STATUS_APPROVED, readers = emptyList())
            }
        }
        true
    }

    override suspend fun setOwnTabStatus(tabId: String, status: OwnTabStatus): Unit = respond {
        // like firestore.rules: the author moves it between private and pending, staying a reader of a private tab
        val tab = ownEditableTab(tabId)
        val readers = if (status == OwnTabStatus.Private) (tab.readers + tab.contributorUserId).distinct() else tab.readers
        tabs[tabId] = tab.copy(status = status.serverName, readers = readers)
        responses.remove(submitter() to tabId)
        Unit
    }

    override suspend fun deleteOwnTab(tabId: String): Unit = respond {
        // like firestore.rules: the author deletes a private tab, not a pending one
        val tab = tabs[tabId] ?: deny()
        if (!tab.isPrivate || !tab.isWrittenBy(signedInUid)) deny()
        tabAccess.keys.removeAll { it.first == tabId }
        tabs.remove(tabId)
        Unit
    }

    /**
     * The tab with [tabId], if the signed-in user wrote it and it's private or pending
     *
     * @throws IllegalStateException as the rules deny anything else
     */
    /** Whether [tuning] is one for the instrument of a tab of [type] and [instrument] (either shape), like `tuningFits` in firestore.rules */
    private fun tuningFits(type: String, instrument: String, tuning: String): Boolean = when (TabType.split(type, instrument).second) {
        null -> tuning in GUITAR_TUNINGS
        "bass" -> tuning in BASS_TUNINGS
        "drums", "piano" -> tuning == ""
        "ukulele" -> tuning in UKULELE_TUNINGS || (type == "Ukulele Chords" && tuning in GUITAR_TUNINGS)
        else -> true
    }

    private fun ownEditableTab(tabId: String): Tab {
        val tab = tabs[tabId] ?: throw IllegalStateException("Fake server: permission-denied")
        if (!tab.isEditableBy(submitter())) throw IllegalStateException("Fake server: permission-denied")
        return tab
    }

    /**
     * Whether the rules let the user with [uid] (null when signed out) read this tab
     */
    private fun Tab.isReadableBy(uid: String?): Boolean =
        status in setOf("approved", Tab.STATUS_PENDING) || (isPrivate && uid != null && uid in readers) ||
            (status in setOf(STATUS_TAKEDOWN, Tab.STATUS_REJECTED) && isWrittenBy(uid))

    override suspend fun fetchArtistId(artistName: String): String = respond {
        if (artistName.isBlank()) return@respond ""
        artists.entries.firstOrNull { it.value == artistName }?.key
            ?: throw NotFoundException("Artist $artistName not found")
    }

    override suspend fun createArtist(artistName: String): String = respond {
        val uid = submitter()
        "fake-artist-${nextId++}".also {
            artists[it] = artistName
            artistCreators[it] = uid
        }
    }

    override suspend fun claimTabs(tabIds: List<String>): List<String> = respond {
        // like the claimTabs Cloud Function
        val uid = signedInUid ?: throw IllegalStateException("Fake server: unauthenticated")
        if (tabIds.size !in 1..TabsBackend.MAX_CLAIMED_TABS) throw IllegalArgumentException("Fake server: invalid-argument")
        for (tab in tabIds.mapNotNull { tabs[it] }) {
            val claimable = tab.status in setOf("approved", Tab.STATUS_PENDING, Tab.STATUS_REJECTED)
            if (tab.contributorUserId != Tab.NO_AUTHOR || !claimable) continue
            tabs[tab.tabId] = tab.copy(contributorUserId = uid, contributorUserName = "")
            responses.remove(Tab.NO_AUTHOR to tab.tabId)?.let { responses[uid to tab.tabId] = it.copy(accountUid = uid) }
        }
        tabIds.filter { tabs[it]?.contributorUserId == uid }
    }

    override suspend fun rateTab(tabId: String, stars: Int, canAskForReview: Boolean): RatingResult = respond {
        // like the rateTab Cloud Function
        val uid = signedInUid ?: throw IllegalStateException("Fake server: unauthenticated")
        if (stars !in 1..5) throw IllegalArgumentException("Fake server: invalid-argument")
        val tab = tabs[tabId]?.takeIf { it.status in setOf("approved", Tab.STATUS_PENDING) } ?: throw NotFoundException("Fake server: tab $tabId not found")  // private tabs can't be rated
        val previous = ratings[uid to tabId]
        val (rating, votes) = if (previous == null) {
            Pair((tab.rating * tab.votes + stars) / (tab.votes + 1), tab.votes + 1)
        } else {
            Pair((tab.rating * tab.votes - previous + stars) / tab.votes, tab.votes)
        }
        ratings[uid to tabId] = stars
        tabs[tabId] = tab.copy(rating = rating, votes = votes)
        val askForReview = canAskForReview && stars == 5 && reviewPrompted.add(uid)
        RatingResult(rating = rating, votes = votes, stars = stars, askForReview = askForReview)
    }

    override suspend fun fetchMyRating(tabId: String): Int? = respond {
        signedInUid?.let { uid -> ratings[uid to tabId] }
    }

    /**
     * The note the user with [uid] has saved on the tab with [tabId], if any
     */
    @Synchronized
    fun noteOf(uid: String, tabId: String): String? = notes[uid to tabId]

    /**
     * The user with [uid] saves [text] as their note on the tab with [tabId] from another device
     */
    @Synchronized
    fun saveNoteElsewhere(uid: String, tabId: String, text: String) {
        notes[uid to tabId] = text
    }

    override suspend fun fetchMyNote(tabId: String): String? = respond {
        signedInUid?.let { uid -> notes[uid to tabId] }
    }

    override suspend fun saveMyNote(tabId: String, text: String): Unit = respond {
        // like firestore.rules: only the signed in user's own note, non-empty and at most 2000 characters
        val uid = signedInUid ?: throw IllegalStateException("Fake server: permission-denied")
        if (text.length > 2000) throw IllegalArgumentException("Fake server: permission-denied")
        if (text.isBlank()) notes.remove(uid to tabId) else notes[uid to tabId] = text
        Unit
    }

    override suspend fun mergeNote(uid: String, tabId: String, merge: (current: String?) -> String?): Boolean = respond {
        if (uid != signedInUid) throw IllegalStateException("Fake server: permission-denied")
        val merged = merge(notes[uid to tabId]) ?: return@respond false
        if (merged.length > 2000) throw IllegalArgumentException("Fake server: permission-denied")
        notes[uid to tabId] = merged
        true
    }

    override suspend fun submitTabEdit(edit: TabEditRequestType): Unit = respond {
        // like firestore.rules: the signed in user's own edit of a tab that's approved or pending
        val uid = submitter()
        val tab = tabs[edit.tab_id] ?: throw IllegalStateException("Fake server: permission-denied")
        if (tab.status !in setOf("approved", "pending")) throw IllegalStateException("Fake server: permission-denied")
        if (edit.content.isEmpty() || edit.summary.length > 500) throw IllegalStateException("Fake server: permission-denied")
        if (!tuningFits(tab.type, tab.instrument, edit.tuning) && edit.tuning != tab.tuning) throw IllegalStateException("Fake server: permission-denied")
        edits[uid to edit.tab_id] = edit
        responses.remove(uid to edit.tab_id)
        Unit
    }

    /** Whether an account gets review emails, which its account server knows */
    var hasReviewEmails: (uid: String) -> Boolean = { true }

    override suspend fun fetchReviewEmails(uid: String): Boolean = respond { hasReviewEmails(uid) }

    override suspend fun fetchReviewResponses(): List<ReviewResponse> = respond {
        responses.filterKeys { (uid, _) -> uid == signedInUid }.values.toList()
    }

    override suspend fun markReviewResponseRead(tabId: String, isFix: Boolean): Unit = respond {
        val key = submitter() to tabId
        responses[key] = responses[key]?.takeIf { it.isFix == isFix }?.copy(isRead = true) ?: throw IllegalStateException("Fake server: not-found")
        Unit
    }

    override suspend fun deleteReviewResponse(tabId: String, isFix: Boolean): Unit = respond {
        val key = submitter() to tabId
        if (responses[key]?.isFix == isFix) responses.remove(key)
        Unit
    }

    override suspend fun fetchMyTabEdit(tabId: String): TabEditRequestType? = respond {
        signedInUid?.let { uid -> edits[uid to tabId] }
    }

    override suspend fun createTabInvite(tabId: String, secret: String, invite: SharingRules.Invite): Unit = respond {
        // like firestore.rules: a reader of a private tab (its author too), with Pro
        val uid = signedInUid ?: deny()
        val tab = tabs[tabId] ?: deny()
        if (!tab.isPrivate || uid !in tab.readers || !isEntitled(uid)) deny()
        if (!SharingRules.isSecret(secret) || invite.by != uid) deny()
        if (invite.expiresAtMs <= now() || invite.expiresAtMs > now() + SharingRules.INVITE_LIFETIME.inWholeMilliseconds) deny()
        invites[tabId to secret] = invite
        Unit
    }

    override suspend fun fetchTabInvite(tabId: String, secret: String): SharingRules.Invite? = respond {
        if (signedInUid == null) deny()
        invites[tabId to secret]
    }

    override suspend fun joinTab(tabId: String, uid: String, access: Map<String, Any>): Unit = respond {
        // like firestore.rules: someone joins a private tab with a live invite, or through a shared
        // playlist they're a member of that's in the tab's shared_via
        if (signedInUid != uid) deny()
        val tab = tabs[tabId] ?: deny()
        if (!tab.isPrivate || uid in tab.readers || tab.readers.size >= SharingRules.MAX_READERS) deny()
        val name = access["name"] as? String ?: deny()
        if (access["uid"] != uid || name.isEmpty() || name.length > SharingRules.MAX_NAME_LENGTH) deny()
        val playlist = access["playlist"] as? String
        if (playlist != null) {
            if (playlist !in tab.sharedVia || uid !in playlistMembers(playlist) || !playlistIsLive(playlist)) deny()
        } else {
            val invite = invites[tabId to (access["invite"] as? String ?: deny())] ?: deny()
            if (invite.expiresAtMs <= now() || invite.by != access["invitedBy"]) deny()
        }
        tabAccess[tabId to uid] = access + ("joinedAt" to now())
        tabs[tabId] = tab.copy(readers = tab.readers + uid)
        Unit
    }

    /** Whether [removeTabReader] waits, as Firestore's writes do offline, until this is false again, while everything else is answered */
    var lateReaderRemovals: Boolean
        get() = readerRemovalsWait.value
        set(value) {
            readerRemovalsWait.value = value
        }

    /** What [lateReaderRemovals] is, for removals waiting for it to change */
    private val readerRemovalsWait = MutableStateFlow(false)

    override suspend fun removeTabReader(tabId: String, uid: String) {
        readerRemovalsWait.first { !it }
        answerRemoval(tabId, uid)
    }

    /** Takes [uid] off the readers of the tab [tabId] */
    private suspend fun answerRemoval(tabId: String, uid: String): Unit = respond {
        // like firestore.rules: a reader leaves, or the author of a private or pending tab removes them
        val me = signedInUid ?: deny()
        val tab = tabs[tabId] ?: deny()
        val leaving = uid == me && !tab.isWrittenBy(me) && uid in tab.readers
        if (!leaving && (!tab.isEditableBy(me) || tab.status == Tab.STATUS_REJECTED)) deny()
        tabAccess.remove(tabId to uid)
        tabs[tabId] = tab.copy(readers = tab.readers - uid)
        Unit
    }

    override suspend fun hasLiveTabInvites(tabId: String, nowMs: Long): Boolean = respond {
        // like firestore.rules: the author lists them all
        if (tabs[tabId]?.isWrittenBy(signedInUid) != true) deny()
        invites.any { (key, invite) -> key.first == tabId && invite.expiresAtMs > nowMs }
    }

    override suspend fun cancelTabInvites(tabId: String, nowMs: Long): Unit = respond {
        // like firestore.rules: the author deletes any of them
        if (tabs[tabId]?.isWrittenBy(signedInUid) != true) deny()
        invites.keys.removeAll { key -> key.first == tabId && invites.getValue(key).expiresAtMs > nowMs }
        Unit
    }

    override suspend fun cancelTabInvitesBy(tabId: String, uid: String): Unit = respond {
        if (tabs[tabId]?.isWrittenBy(signedInUid) != true && signedInUid != uid) deny()
        invites.keys.removeAll { key -> key.first == tabId && invites.getValue(key).by == uid }
        Unit
    }

    override suspend fun fetchTabAccess(tabId: String): List<SharingRules.Access> = respond {
        // like firestore.rules: only the author lists how everyone joined
        if (tabs[tabId]?.isWrittenBy(signedInUid) != true) deny()
        tabAccess.filterKeys { (id, _) -> id == tabId }.map { (key, fields) -> SharingRules.parseAccess(key.second, fields) }
    }

    override suspend fun fetchTabAccess(tabId: String, uid: String): SharingRules.Access? = respond {
        if (signedInUid != uid && tabs[tabId]?.isWrittenBy(signedInUid) != true) deny()
        tabAccess[tabId to uid]?.let { SharingRules.parseAccess(uid, it) }
    }

    override suspend fun shareTabVia(tabId: String, playlistId: String): Unit = respond {
        // like firestore.rules: the author of a private or pending tab, at most 20 playlists
        val tab = ownEditableTab(tabId)
        val sharedVia = (tab.sharedVia + playlistId).distinct()
        if (sharedVia.size > SharingRules.MAX_SHARED_VIA) deny()
        tabs[tabId] = tab.copy(sharedVia = sharedVia)
        Unit
    }

    /** Every chord following calibration uploaded, in order */
    val chordFollowCalibrations = mutableListOf<ChordFollowCalibrationReport>()

    override suspend fun addChordFollowCalibration(report: ChordFollowCalibrationReport): Unit = respond {
        chordFollowCalibrations.add(report)
        Unit
    }

    /** Every chord following session report uploaded, in order */
    val chordFollowSessions = mutableListOf<ChordFollowSessionReport>()

    override suspend fun addChordFollowSession(report: ChordFollowSessionReport): Unit = respond {
        chordFollowSessions.add(report)
        Unit
    }

    //#endregion

    //#region sharing private tabs

    /**
     * Whether the user with this uid has Pro, which creating invites needs. Set by [TestApp] from
     * its account server.
     */
    var isEntitled: (uid: String) -> Boolean = { true }

    /**
     * The server's time in epoch milliseconds, which invites expire by. Set by [TestApp] to its clock.
     */
    var now: () -> Long = { Clock.System.now().toEpochMilliseconds() }

    /**
     * The members of the shared playlist with this ID, which the rules look up when someone joins a
     * tab through it. Set by [TestApp] from its playlist server.
     */
    var playlistMembers: (playlistId: String) -> List<String> = { emptyList() }

    /**
     * Whether the playlist with this ID exists and isn't deleted. Set by [TestApp] from its playlist server.
     */
    var playlistIsLive: (playlistId: String) -> Boolean = { false }

    private val invites = mutableMapOf<Pair<String, String>, SharingRules.Invite>()  // (tab ID, secret) to invite
    private val tabAccess = mutableMapOf<Pair<String, String>, Map<String, Any?>>()  // (tab ID, uid) to how they joined

    /**
     * Take down the private tab with [tabId] after a copyright notice (status `takedown`): only its
     * author can still read it
     */
    @Synchronized
    fun takeDownPrivateTab(tabId: String) {
        tabs[tabId] = tabs.getValue(tabId).copy(status = STATUS_TAKEDOWN)
    }

    private fun deny(): Nothing = throw AccessDeniedException("Fake server: permission-denied")

    //#endregion

    //#region private helpers

    /**
     * The uid submissions are made as. Like the real client, refuses when nobody is signed in.
     */
    private fun submitter(): String = signedInUid ?: throw IllegalStateException("Sign in to submit songs, tabs and edits")

    /**
     * Answer a request, unless the network is set to fail
     */
    private val lock = Mutex()

    private suspend fun <T> respond(answer: () -> T): T {
        when (failure) {
            null -> {}
            Failure.AnswerLost -> {
                lock.withLock { answer() }
                awaitCancellation()
            }
            Failure.Offline -> throw TabsBackend.NoInternetException("Fake network is offline")
            Failure.Timeout -> awaitCancellation()
            Failure.Late -> {
                failures.first { it != Failure.Late }
                return respond(answer)
            }
            Failure.NotFound -> throw NotFoundException("Fake server: not found")
            Failure.UnavailableForLegalReasons -> throw TabsBackend.UnavailableForLegalReasonsException("Fake server: 451")
            Failure.Unexpected -> throw IllegalStateException("Fake server: unexpected error")
        }
        return lock.withLock { answer() }
    }

    //#endregion

    companion object {
        /** Songs per page of search results, as tabslite.com sends */
        const val SEARCH_PAGE_SIZE = 20

        /** The most search suggestions the real server sends */
        private const val SUGGESTIONS_PER_QUERY = 10

        /** The status of a tab taken down after a copyright notice */
        private const val STATUS_TAKEDOWN = "takedown"

        /** firestore.rules' `guitarTunings()` */
        private val GUITAR_TUNINGS = setOf(
            "B E A D F# B", "B F# B E G# C#", "Bb F Bb Eb G C", "C F Bb Eb G C", "C G C F A D", "C G C G C E", "C# F# B E G# C#",
            "D A D F# A D", "D A D G A D", "D A D G B D", "D A D G B E", "D G D G B D", "E A D G B E", "E B E G# B E", "Eb Ab Db Gb Bb Eb",
        )
        /** firestore.rules' `bassTunings()` */
        private val BASS_TUNINGS = setOf("C G C F", "D A D G", "E A D G", "Eb Ab Db Gb")
        /** firestore.rules' `ukuleleTunings()` */
        private val UKULELE_TUNINGS = setOf("D G B E", "G C E A")
    }
}
