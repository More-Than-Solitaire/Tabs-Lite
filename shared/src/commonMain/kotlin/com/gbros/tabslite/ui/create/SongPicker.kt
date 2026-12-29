package com.gbros.tabslite.ui.create

import com.gbros.tabslite.LoadingState
import com.gbros.tabslite.data.TabRepository
import com.gbros.tabslite.data.tab.SongGenre
import com.gbros.tabslite.data.tab.SongSearchResult
import com.gbros.tabslite.data.tab.TabFile
import com.gbros.tabslite.data.tab.TabType
import com.gbros.tabslite.ui.common.Message
import com.gbros.tabslite.utilities.AppLog
import com.gbros.tabslite.utilities.ErrorReports
import com.gbros.tabslite.utilities.NotFoundException
import com.gbros.tabslite.utilities.TAG
import com.gbros.tabslite.utilities.TabsBackend
import com.gbros.tabslite.utilities.UsageMetrics
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.Duration.Companion.seconds

/** A song a new tab can be written for, as the song picker lists it */
data class SongChoice(val songId: String, val songName: String, val artistName: String)

/** What's known about the artist typed for a new song */
enum class ArtistMatch {
    /** Nothing typed yet, or it couldn't be looked up (it's looked up again when the tab is submitted) */
    Unknown,
    Checking,
    Existing,
    New,
}

/** Nothing is written until the tab is submitted, so a song and artist are only added along with a tab. */
data class SongPickerState(
    /** The sheet keeps what its field shows itself, and takes this again when [revision] goes up. */
    val query: String = "",
    /** The songs found for [query] */
    val results: List<SongChoice> = emptyList(),

    /** [LoadingState.NotStarted] until there's enough to search for */
    val searchState: LoadingState = LoadingState.NotStarted,
    /** The name of the new song the user can describe instead of picking one found */
    val newSongName: String = "",
    /** The new song's artist */
    val newSongArtist: String = "",
    /** The new song's genre; [SongGenre.Other] until one is picked */
    val newSongGenre: SongGenre = SongGenre.Other,
    /** Whether [newSongArtist] is an existing artist or a new one, once it's been looked up */
    val artistMatch: ArtistMatch = ArtistMatch.Unknown,

    /** Goes up when the ViewModel filled in [query] or the new song itself, so the sheet's fields show it */
    val revision: Int = 0,
) {
    /** Whether the new song has a name, an artist and a genre, so it can be picked */
    val canPickNewSong: Boolean get() = newSongName.isNotBlank() && newSongArtist.isNotBlank() && newSongGenre != SongGenre.Other
}

/** Finding or describing the song of a new tab, for the create screen's ViewModel, which is what picks it for the tab */
internal class SongPicker(
    /** Where the searches run: the ViewModel's scope */
    private val scope: CoroutineScope,
    /** Where songs and artists are looked for */
    private val tabs: TabRepository,
    /** Told the song that [prefill] searched for, once it's found */
    private val onImportedSongFound: (SongChoice) -> Unit,
) {
    /** A song to add along with its tab; [artistId] is null unless the artist is known to exist */
    data class NewSong(val songName: String, val artistName: String, val genre: SongGenre, val artistId: String?)

    /** The current [SongPickerState] */
    private val _state = MutableStateFlow(SongPickerState())

    /** What the song picker shows */
    val state: StateFlow<SongPickerState> = _state.asStateFlow()

    /** The ID of the artist [SongPickerState.newSongArtist] names, once found */
    private var artistId: String? = null

    /** The running song search, which the next one cancels */
    private var searchJob: Job? = null

    /** The running artist lookup, which the next one cancels */
    private var artistLookupJob: Job? = null

    /** Whether a song search was already counted with [UsageMetrics.searchScreenOpened] */
    private var searchCounted = false

    /** The song an imported file names, to pick once the search for it finds it */
    private var pickWhenFound: TabFile.Song? = null

    /** Takes in the query as typed, and searches for it once the typing pauses */
    fun queryUpdated(query: String) {
        if (query == _state.value.query) return
        pickWhenFound = null
        _state.update { it.copy(query = query) }
        searchSongs(query, wait = true)
    }

    /** The pause if [wait] is so typing doesn't search for every letter. */
    private fun searchSongs(query: String, wait: Boolean) {
        searchJob?.cancel()
        val trimmed = query.trim()
        if (trimmed.length < MIN_QUERY_LENGTH) {
            _state.update { it.copy(results = emptyList(), searchState = LoadingState.NotStarted) }
            return
        }
        _state.update { it.copy(searchState = LoadingState.Loading) }
        searchJob = scope.launch {
            if (wait) delay(SEARCH_DELAY)
            if (!searchCounted) {
                searchCounted = true
                UsageMetrics.searchScreenOpened("song_selection")
            }
            val (results, searchState) = try {
                val found = withTimeoutOrNull(SEARCH_TIMEOUT) { findSongs(trimmed) }
                if (found == null) emptyList<SongChoice>() to LoadingState.Error(Message.SearchTimeout) else found to LoadingState.Success
            } catch (ex: CancellationException) {
                throw ex
            } catch (ex: TabsBackend.NoInternetException) {
                emptyList<SongChoice>() to LoadingState.Error(Message.SearchNoInternet)
            } catch (ex: Exception) {
                ErrorReports.unexpected(TAG, "Unexpected error searching for the song of a new tab", ex, "create_tab.song_search")
                emptyList<SongChoice>() to LoadingState.Error(Message.SearchUnexpectedError)
            }
            _state.update { it.copy(results = results, searchState = searchState) }
            pickWhenFound?.let { song ->
                pickWhenFound = null
                pickImportedSong(song, results)
            }
        }
    }

    /** Also songs users added that are named exactly [query], which search doesn't return */
    private suspend fun findSongs(query: String): List<SongChoice> {
        val exactMatches = try {
            tabs.refreshExactMatches(query, allowPending = true)
            tabs.observeExactMatches(query, allowPending = true).first()
        } catch (ex: CancellationException) {
            throw ex
        } catch (ex: Exception) {
            // best effort: the search results don't depend on this
            AppLog.w(TAG, "Couldn't fetch exact song name matches", ex)
            emptyList()
        }
        val found = tabs.search(query, artistId = null, types = TabType.entries.toSet()).nextPage()
        return SongSearchResult.groupBySong(exactMatches + found).map { SongChoice(it.song.songId, it.song.songName, it.song.artistName) }
    }

    /** Takes in the new song as described, and looks its artist up once the typing pauses */
    fun newSongUpdated(songName: String, artistName: String, genre: SongGenre) {
        val artistChanged = artistName.trim() != _state.value.newSongArtist.trim()
        _state.update { it.copy(newSongName = songName, newSongArtist = artistName, newSongGenre = genre) }
        if (artistChanged) lookUpArtist(artistName.trim(), wait = true)
    }

    /** The pause if [wait] is so typing doesn't look up every letter. */
    private fun lookUpArtist(artistName: String, wait: Boolean) {
        artistLookupJob?.cancel()
        artistId = null
        if (artistName.isEmpty()) {
            _state.update { it.copy(artistMatch = ArtistMatch.Unknown) }
            return
        }
        _state.update { it.copy(artistMatch = ArtistMatch.Checking) }
        artistLookupJob = scope.launch {
            if (wait) delay(ARTIST_LOOKUP_DELAY)
            val match = try {
                artistId = tabs.findArtistId(artistName)
                ArtistMatch.Existing
            } catch (ex: CancellationException) {
                throw ex
            } catch (ex: NotFoundException) {
                ArtistMatch.New
            } catch (ex: Exception) {
                // it's looked up again when the tab is submitted
                AppLog.w(TAG, "Couldn't look up the artist of a new song", ex)
                ArtistMatch.Unknown
            }
            _state.update { it.copy(artistMatch = match) }
        }
    }

    /** Searches for the [song] an imported file names, to pick it once found; also describes it as the new song, in case it isn't */
    fun prefill(song: TabFile.Song) {
        _state.update {
            it.copy(query = song.title, newSongName = song.title, newSongArtist = song.artist.orEmpty(), revision = it.revision + 1)
        }
        song.artist?.let { lookUpArtist(it.trim(), wait = false) }
        pickWhenFound = song
        searchSongs(song.title, wait = false)
    }

    /** Hands the one song in [results] that is [song] to [onImportedSongFound], if there's just one */
    private fun pickImportedSong(song: TabFile.Song, results: List<SongChoice>) {
        results.filter { found ->
            found.songName.equals(song.title.trim(), ignoreCase = true) &&
                (song.artist == null || found.artistName.equals(song.artist.trim(), ignoreCase = true))
        }.singleOrNull()?.let(onImportedSongFound)
    }

    /** Searches for [query] at once, and starts the new song's name with it */
    fun searchFor(query: String) {
        _state.update { it.copy(query = query, newSongName = query, revision = it.revision + 1) }
        searchSongs(query, wait = false)
    }

    /** Fills in the new song, whose genre is still to be picked */
    fun describeNewSong(songName: String, artistName: String) {
        _state.update { it.copy(newSongName = songName, newSongArtist = artistName, revision = it.revision + 1) }
        lookUpArtist(artistName, wait = false)
    }

    /** The new song as described, or null while something's missing */
    fun newSong(): NewSong? {
        val new = _state.value
        if (!new.canPickNewSong) return null
        return NewSong(new.newSongName.trim(), new.newSongArtist.trim(), new.newSongGenre, artistId.takeIf { new.artistMatch == ArtistMatch.Existing })
    }

    /** How soon it searches */
    private companion object {
        /** Queries shorter than this, once trimmed, aren't searched for */
        const val MIN_QUERY_LENGTH = 2

        /** How long typing pauses before it searches */
        val SEARCH_DELAY = 400.milliseconds

        /** How long a search can take before it shows [Message.SearchTimeout] */
        val SEARCH_TIMEOUT = 15.seconds

        /** How long typing pauses before the new song's artist is looked up */
        val ARTIST_LOOKUP_DELAY = 600.milliseconds
    }
}
