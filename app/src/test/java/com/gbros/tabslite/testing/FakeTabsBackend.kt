package com.gbros.tabslite.testing

import android.content.res.Resources.NotFoundException
import com.gbros.tabslite.data.SearchSuggestions
import com.gbros.tabslite.data.chord.ChordVariation
import com.gbros.tabslite.data.chord.Instrument
import com.gbros.tabslite.data.servertypes.SearchRequestType
import com.gbros.tabslite.data.servertypes.SongRequestType
import com.gbros.tabslite.data.servertypes.TabRequestType
import com.gbros.tabslite.data.tab.TabDataType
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

    private val tabs = linkedMapOf<String, TabDataType>()
    private val songs = linkedMapOf<String, SongRequestType>()
    private val artists = linkedMapOf<String, String>()  // artist ID to name
    private val chords = mutableMapOf<Pair<String, Instrument>, MutableList<ChordVariation>>()
    private val suggestionsByPrefix = mutableMapOf<String, List<String>>()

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
    ): TabDataType {
        val artistId = artists.entries.firstOrNull { it.value == artistName }?.key
            ?: "7567-${nextId++}".also { artists[it] = artistName }
        val song = songs.values.firstOrNull { it.song_name == songName && it.artist_name == artistName }
            ?: SongRequestType(song_id = "7567-${nextId++}", song_name = songName, artist_name = artistName, artist_id = artistId, status = "approved")
                .also { songs[it.song_id] = it }

        val tab = TabDataType(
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
        )
        tabs[tab.tabId] = tab
        return tab.copy()
    }

    /**
     * Put a chord fingering online.
     *
     * @param [frets] the fret held on each string, low to high; -1 for a muted string, 0 for open
     */
    @Synchronized
    fun addChord(chord: String, frets: List<Int>, instrument: Instrument = Instrument.Guitar) {
        val variations = chords.getOrPut(chord to instrument) { mutableListOf() }
        val variation = TabRequestType.ChordInfo.VarInfo(
            id = "$chord-${instrument.name}-${variations.size}",
            frets = frets,
            fingers = frets.map { 0 },
        ).toChordVariation(chord, instrument)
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
    fun tabsOf(songName: String): List<TabDataType> = tabs.values.filter { it.songName == songName }.map { it.copy() }

    //#endregion

    //#region TabsBackend

    override suspend fun search(title: String, artistId: String?, page: Int): SearchRequestType = respond {
        val matches = tabs.values.filter { tab ->
            tab.status == "approved" &&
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

    override suspend fun fetchTabs(tabIds: List<String>): List<TabDataType> = respond {
        val found = tabIds.mapNotNull { tabs[it]?.copy() }
        if (found.isEmpty()) throw NotFoundException("Tabs (${tabIds.joinToString()}) not found")
        found
    }

    override suspend fun fetchTopTabs(): List<TabDataType> = respond {
        val ids = topTabIds ?: tabs.values.sortedByDescending { it.votes }.map { it.tabId }
        // like the real server, Popular lists tabs without their content
        ids.mapNotNull { tabs[it]?.copy(content = "") }
    }

    override suspend fun fetchTabsBySongId(songId: String): List<TabDataType> = respond {
        tabs.values
            .filter { it.songId == songId && it.status == "approved" && it.type == "Chords" && it.content.isNotBlank() }
            .map { it.copy() }
    }

    override suspend fun fetchTabsBySongName(songName: String, allowPending: Boolean): List<TabDataType> = respond {
        val allowedStatuses = if (allowPending) setOf("approved", "pending") else setOf("approved")
        tabs.values
            .filter { it.songName == songName && it.status in allowedStatuses && it.content.isNotBlank() }
            .map { it.copy() }
    }

    override suspend fun fetchChordVariations(chordIds: List<CharSequence>, instrument: Instrument): Map<String, List<ChordVariation>> = respond {
        chordIds.map { it.toString() }.distinct()
            .mapNotNull { chord -> chords[chord to instrument]?.let { chord to it.toList() } }
            .toMap()
    }

    override suspend fun createSong(song: SongRequestType): String = respond {
        val existing = songs.values.firstOrNull {
            it.song_name == song.song_name && it.artist_name == song.artist_name &&
                it.artist_id == song.artist_id && it.song_genre == song.song_genre
        }
        existing?.song_id ?: "fake-song-${nextId++}".also { id -> songs[id] = song.copy(song_id = id) }
    }

    override suspend fun fetchSongDetails(songId: String): SongRequestType? = respond {
        songs[songId]?.copy()
    }

    override suspend fun createTab(tab: TabRequestType): TabDataType = respond {
        val song = songs[tab.song_id] ?: throw NotFoundException("Song ${tab.song_id} not found")
        tab.artist_id = song.artist_id
        tab.artist_name = song.artist_name
        tab.song_genre = song.song_genre
        tab.song_name = song.song_name
        tab.date = System.currentTimeMillis()
        tab.id = "fake-tab-${nextId++}"
        val created = tab.getTabFull()
        tabs[created.tabId] = created
        created.copy()
    }

    override suspend fun fetchArtistId(artistName: String): String = respond {
        if (artistName.isBlank()) return@respond ""
        artists.entries.firstOrNull { it.value == artistName }?.key
            ?: throw NotFoundException("Artist $artistName not found")
    }

    override suspend fun createArtist(artistName: String): String = respond {
        "fake-artist-${nextId++}".also { artists[it] = artistName }
    }

    //#endregion

    //#region private helpers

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

    private fun TabDataType.toSearchResult() = SearchRequestType.SearchResultTab(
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
