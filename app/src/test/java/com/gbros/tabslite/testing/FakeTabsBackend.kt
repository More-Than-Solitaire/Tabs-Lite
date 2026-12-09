package com.gbros.tabslite.testing

import android.content.res.Resources.NotFoundException
import com.gbros.tabslite.data.SearchSuggestions
import com.gbros.tabslite.data.chord.ChordTuning
import com.gbros.tabslite.data.chord.ChordVariation
import com.gbros.tabslite.data.chord.Instrument
import com.gbros.tabslite.data.servertypes.SearchRequestType
import com.gbros.tabslite.data.servertypes.SongRequestType
import com.gbros.tabslite.data.servertypes.TabEditRequestType
import com.gbros.tabslite.data.servertypes.TabRequestType
import com.gbros.tabslite.data.tab.Tab
import com.gbros.tabslite.data.tab.TabType
import com.gbros.tabslite.utilities.RatingResult
import com.gbros.tabslite.utilities.TabsBackend
import kotlinx.coroutines.awaitCancellation

/**
 * An in-memory stand-in for the internet: the songs, tabs and chord fingerings that "exist online".
 * Put content online with [addTab] and [addChord], and make the network misbehave with [failure].
 *
 * It behaves like the real servers rather than recording calls: tests check what the user sees, not
 * what was requested.
 */
class FakeTabsBackend : TabsBackend {

    /**
     * Ways the network can go wrong. While [failure] is set, every request fails this way.
     */
    enum class Failure {
        /** The device has no internet connection */
        Offline,

        /** The server never answers; requests hang until whoever made them gives up */
        Timeout,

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
    @Volatile
    var failure: Failure? = null

    private val tabs = linkedMapOf<String, Tab>()
    private val takenDown = mutableSetOf<String>()  // tab IDs search lists but Firestore doesn't have
    private val songs = linkedMapOf<String, SongRequestType>()
    private val artists = linkedMapOf<String, String>()  // artist ID to name
    private val artistCreators = mutableMapOf<String, String>()  // artist ID to the uid that submitted it
    private val chords = mutableMapOf<Pair<String, ChordTuning>, MutableList<ChordVariation>>()
    private val suggestionsByPrefix = mutableMapOf<String, List<String>>()
    private val ratings = mutableMapOf<Pair<String, String>, Int>()  // (user ID, tab ID) to stars
    private val notes = mutableMapOf<Pair<String, String>, String>()  // (user ID, tab ID) to note
    private val edits = mutableMapOf<Pair<String, String>, TabEditRequestType>()  // (user ID, tab ID) to suggested fix

    /**
     * The user the server sees as signed in, or null if nobody is. Set by [TestApp.signIn].
     */
    @Volatile
    var signedInUid: String? = null

    /**
     * Tab IDs in Popular order. Defaults to every tab, most votes first.
     */
    var topTabIds: List<String>? = null

    private var nextId = 1000

    //#region putting content online

    /**
     * Put a tab online. Tabs of the same song (same [songName] and [artistName]) are versions of one
     * song.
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
        status: String = "approved",
        versionDescription: String = "",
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
            type = type,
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
        )
        tabs[tab.tabId] = tab
        return tab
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
     * Mark a tab as taken down for legal reasons, as the backend does: it stays online with status
     * [Tab.TAKEDOWN_STATUS] and its content removed, so it can still be listed as removed.
     */
    @Synchronized
    fun takeDownForLegalReasons(tabId: String) {
        tabs[tabId] = tabs.getValue(tabId).copy(status = Tab.TAKEDOWN_STATUS, content = "")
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

    /**
     * Set the search suggestions offered for queries starting with [prefix] (at most 5 characters,
     * like the real server). Without this, suggestions are the names of songs containing the query.
     */
    @Synchronized
    fun setSearchSuggestions(prefix: String, suggestions: List<String>) {
        suggestionsByPrefix[prefix.take(SUGGESTION_QUERY_LENGTH)] = suggestions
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
        val typeNames = types.map { it.serverName }
        val matches = tabs.values.filter { tab ->
            tab.status == "approved" &&
                tab.type in typeNames &&
                tab.songName.contains(title, ignoreCase = true) &&
                (artistId.isNullOrBlank() || artistId == "0" || tab.artistId == artistId || tab.artistId == "7567-$artistId")
        }
        val pageOfMatches = matches.drop((page - 1) * SEARCH_PAGE_SIZE).take(SEARCH_PAGE_SIZE)
        if (pageOfMatches.isEmpty()) {
            SearchRequestType()
        } else {
            SearchRequestType(pageOfMatches.map { it.toSearchResult() }, emptyList())
        }
    }

    override suspend fun searchSuggest(query: String): SearchSuggestions? = respond {
        val prefix = query.take(SUGGESTION_QUERY_LENGTH)
        val suggestions = suggestionsByPrefix[prefix]
            ?: songs.values.map { it.song_name.lowercase() }.filter { it.contains(prefix, ignoreCase = true) }.distinct()
        if (suggestions.isEmpty()) null else SearchSuggestions(prefix, suggestions)
    }

    override suspend fun fetchTabs(tabIds: List<String>): List<Tab> = respond {
        val found = tabIds.filter { it !in takenDown }.mapNotNull { tabs[it] }
        if (found.isEmpty()) throw NotFoundException("Tabs (${tabIds.joinToString()}) not found")
        found
    }

    override suspend fun fetchTopTabs(): List<Tab> = respond {
        val ids = topTabIds ?: tabs.values.sortedByDescending { it.votes }.map { it.tabId }
        // like the real server, Popular lists tabs without their content
        ids.mapNotNull { tabs[it]?.copy(content = "") }
    }

    override suspend fun fetchTabsBySongId(songId: String): List<Tab> = respond {
        tabs.values
            .filter { it.songId == songId && it.tabId !in takenDown && ((it.status == "approved" && it.content.isNotBlank()) || it.isTakenDown()) }
    }

    override suspend fun fetchTabsBySongName(songName: String, allowPending: Boolean): List<Tab> = respond {
        val allowedStatuses = if (allowPending) setOf("approved", "pending") else setOf("approved")
        tabs.values
            .filter { it.songName == songName && it.status in allowedStatuses && it.content.isNotBlank() && it.tabId !in takenDown }
    }

    override suspend fun fetchChordVariations(chordIds: List<CharSequence>, tuning: ChordTuning): Map<String, List<ChordVariation>> = respond {
        chordIds.map { it.toString() }.distinct()
            .mapNotNull { chord -> chords[chord to tuning]?.let { chord to it.toList() } }
            .toMap()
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

    override suspend fun createTab(tab: TabRequestType): Tab = respond {
        tab.contributor = TabRequestType.ContributorInfo(user_id = submitter(), username = "")
        val song = songs[tab.song_id] ?: throw NotFoundException("Song ${tab.song_id} not found")
        tab.artist_id = song.artist_id
        tab.artist_name = song.artist_name
        tab.song_genre = song.song_genre
        tab.song_name = song.song_name
        tab.date = System.currentTimeMillis()
        tab.id = "fake-tab-${nextId++}"
        val created = tab.toTab()
        tabs[created.tabId] = created
        created
    }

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

    override suspend fun rateTab(tabId: String, stars: Int): RatingResult = respond {
        // like the rateTab Cloud Function
        val uid = signedInUid ?: throw IllegalStateException("Fake server: unauthenticated")
        if (stars !in 1..5) throw IllegalArgumentException("Fake server: invalid-argument")
        val tab = tabs[tabId] ?: throw NotFoundException("Fake server: tab $tabId not found")
        val previous = ratings[uid to tabId]
        val (rating, votes) = if (previous == null) {
            Pair((tab.rating * tab.votes + stars) / (tab.votes + 1), tab.votes + 1)
        } else {
            Pair((tab.rating * tab.votes - previous + stars) / tab.votes, tab.votes)
        }
        ratings[uid to tabId] = stars
        tabs[tabId] = tab.copy(rating = rating, votes = votes)
        RatingResult(rating = rating, votes = votes, stars = stars)
    }

    override suspend fun fetchMyRating(tabId: String): Int? = respond {
        signedInUid?.let { uid -> ratings[uid to tabId] }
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

    override suspend fun submitTabEdit(edit: TabEditRequestType): Unit = respond {
        // like firestore.rules: the signed in user's own edit of a tab that's approved or pending
        val uid = submitter()
        val tab = tabs[edit.tab_id] ?: throw IllegalStateException("Fake server: permission-denied")
        if (tab.status !in setOf("approved", "pending")) throw IllegalStateException("Fake server: permission-denied")
        if (edit.content.isEmpty() || edit.summary.length > 500) throw IllegalStateException("Fake server: permission-denied")
        edits[uid to edit.tab_id] = edit
        Unit
    }

    override suspend fun fetchMyTabEdit(tabId: String): TabEditRequestType? = respond {
        signedInUid?.let { uid -> edits[uid to tabId] }
    }

    //#endregion

    //#region private helpers

    /**
     * The uid submissions are made as. Like the real client, refuses when nobody is signed in.
     */
    private fun submitter(): String = signedInUid ?: throw IllegalStateException("Sign in to submit songs, tabs and edits")

    /**
     * Answer a request, unless the network is set to fail
     */
    private suspend fun <T> respond(answer: () -> T): T {
        when (failure) {
            null -> {}
            Failure.Offline -> throw TabsBackend.NoInternetException("Fake network is offline")
            Failure.Timeout -> awaitCancellation()
            Failure.NotFound -> throw NotFoundException("Fake server: not found")
            Failure.UnavailableForLegalReasons -> throw TabsBackend.UnavailableForLegalReasonsException("Fake server: 451")
            Failure.Unexpected -> throw IllegalStateException("Fake server: unexpected error")
        }
        return synchronized(this) { answer() }
    }

    private fun Tab.toSearchResult() = SearchRequestType.SearchResultTab(
        id = tabId.removePrefix("7567-").toInt(),
        song_id = songId.removePrefix("7567-").toInt(),
        song_name = songName,
        artist_id = artistId.removePrefix("7567-").toInt(),
        artist_name = artistName,
        type = type,
        version = version,
        votes = votes,
        difficulty = difficulty,
        rating = rating,
        status = status,
        preset_id = 0,
        tab_access_type = tabAccessType,
        tp_version = 0,
        tonality_name = tonalityName,
        version_description = versionDescription,
        verified = if (isVerified) 1 else 0,
    )

    //#endregion

    companion object {
        /** Results per page of search results */
        const val SEARCH_PAGE_SIZE = 50

        /** The real server only looks at this many characters of a search suggestion query */
        private const val SUGGESTION_QUERY_LENGTH = 5
    }
}
