package com.gbros.tabslite.ui.create

import android.content.res.Resources
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.gbros.tabslite.LoadingState
import com.gbros.tabslite.R
import com.gbros.tabslite.data.AccountRepository
import com.gbros.tabslite.data.TabRepository
import com.gbros.tabslite.data.servertypes.SongRequestType
import com.gbros.tabslite.data.tab.SongGenre
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

/**
 * What the create song screen shows, apart from the song name the user is typing, which
 * [CreateSongViewModel] keeps as Compose state
 */
data class CreateSongUiState(
    val artistName: String = "",

    /**
     * Progress of finding (or creating) the artist's ID for [artistName]
     */
    val artistFetchState: LoadingState = LoadingState.NotStarted,

    val songGenre: SongGenre = SongGenre.Other,

    /**
     * Progress of creating the song. Once it succeeds, the screen continues to [newSongId].
     */
    val songCreationState: LoadingState = LoadingState.NotStarted,

    val newSongId: String? = null,

    /**
     * Whether everything needed to create the song has been filled in
     */
    val canCreate: Boolean = false,

    /**
     * Whether someone is signed in. Songs and artists can only be submitted while signed in.
     */
    val isSignedIn: Boolean = false,
)

/**
 * Adding a song that doesn't exist yet, so a tab can be written for it
 */
class CreateSongViewModel(initialSongName: String, private val tabs: TabRepository, account: AccountRepository) : ViewModel() {

    private data class Form(
        val artistName: String = "",
        val artistId: String = "",
        val artistFetchState: LoadingState = LoadingState.NotStarted,
        val songGenre: SongGenre = SongGenre.Other,
        val songCreationState: LoadingState = LoadingState.NotStarted,
        val newSongId: String? = null,
    )

    private val form = MutableStateFlow(Form())

    /**
     * The song name being typed. Compose state rather than a flow, so the text field always shows
     * what was just typed.
     */
    var songName: String by mutableStateOf(initialSongName)
        private set

    private val songNames = MutableStateFlow(initialSongName)

    val state: StateFlow<CreateSongUiState> = combine(form, songNames, account.signedInUid) { form, songName, uid ->
        CreateSongUiState(
            artistName = form.artistName,
            artistFetchState = form.artistFetchState,
            songGenre = form.songGenre,
            songCreationState = form.songCreationState,
            newSongId = form.newSongId,
            canCreate = songName.isNotEmpty() && form.artistName.isNotEmpty() && form.songGenre != SongGenre.Other &&
                form.artistId.isNotEmpty() && form.artistFetchState is LoadingState.Success,
            isSignedIn = uid != null,
        )
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), CreateSongUiState())

    fun songNameUpdated(name: String) {
        songName = name
        songNames.value = name
    }

    fun songGenreUpdated(genre: SongGenre) = form.update { it.copy(songGenre = genre) }

    /**
     * Use [name] as the artist, looking up its ID
     */
    fun artistNameUpdated(name: String) {
        val trimmed = name.trim()
        if (trimmed.isEmpty()) {
            form.update { it.copy(artistName = "", artistId = "", artistFetchState = LoadingState.NotStarted) }
            return
        }

        form.update { it.copy(artistName = trimmed, artistFetchState = LoadingState.Loading) }
        viewModelScope.launch {
            val result = try {
                val artistId = tabs.findArtistId(trimmed)
                form.value.copy(artistId = artistId, artistFetchState = LoadingState.Success)
            } catch (ex: CancellationException) {
                throw ex
            } catch (ex: Resources.NotFoundException) {
                form.value.copy(artistFetchState = LoadingState.Error(messageStringRef = R.string.message_artist_name_not_found))
            } catch (ex: Exception) {
                form.value.copy(artistFetchState = LoadingState.Error(messageStringRef = R.string.message_error_fetching_artist_id, errorDetails = ex.message.toString()))
            }
            form.value = result
        }
    }

    /**
     * Create the artist that wasn't found
     */
    fun createNewArtist() {
        val artistName = form.value.artistName
        if (artistName.isBlank()) return

        form.update { it.copy(artistFetchState = LoadingState.Loading) }
        viewModelScope.launch {
            try {
                val newArtistId = tabs.createArtist(artistName)
                form.update { it.copy(artistId = newArtistId, artistFetchState = LoadingState.Success) }
            } catch (ex: CancellationException) {
                throw ex
            } catch (ex: Exception) {
                form.update { it.copy(artistFetchState = LoadingState.Error(messageStringRef = R.string.message_error_creating_artist, errorDetails = ex.message.toString())) }
            }
        }
    }

    fun createSong() {
        val current = form.value
        val song = SongRequestType(
            song_name = songName,
            artist_name = current.artistName,
            artist_id = current.artistId,
            song_genre = current.songGenre.toString(),
            total_votes = 0,
            versions_count = 0,
            status = "pending"
        )
        viewModelScope.launch {
            try {
                val songId = tabs.createSong(song)
                form.update { it.copy(newSongId = songId, songCreationState = LoadingState.Success) }
            } catch (ex: CancellationException) {
                throw ex
            } catch (ex: Exception) {
                form.update { it.copy(songCreationState = LoadingState.Error(messageStringRef = R.string.message_error_creating_song, errorDetails = ex.message.toString())) }
            }
        }
    }
}
