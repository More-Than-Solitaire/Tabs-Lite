package com.gbros.tabslite.ui.playlist

import com.gbros.tabslite.utilities.AppLog
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.gbros.tabslite.data.PlaylistRepository
import com.gbros.tabslite.data.sync.SharedPlaylist
import com.gbros.tabslite.utilities.TAG
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.transformLatest
import kotlinx.coroutines.launch

/**
 * What the shared playlist screen shows
 */
data class SharedPlaylistUiState(
    val status: Status = Status.Loading,

    /**
     * Whether a copy of the playlist is being saved
     */
    val isSaving: Boolean = false,
) {
    sealed interface Status {
        data object Loading : Status

        /** The link is wrong, or the owner stopped sharing the playlist */
        data object NotFound : Status

        /** The playlist couldn't be loaded, for example while offline */
        data object Error : Status

        data class Loaded(val playlist: SharedPlaylist.Snapshot) : Status
    }
}

/**
 * A playlist someone shared. Anyone with the link can open it, signed in or not.
 */
@OptIn(ExperimentalCoroutinesApi::class)
class SharedPlaylistViewModel(
    private val shareId: String,
    private val playlists: PlaylistRepository,
) : ViewModel() {

    private val reloads = MutableStateFlow(0)

    private val isSaving = MutableStateFlow(false)

    private val status = reloads.transformLatest {
        emit(SharedPlaylistUiState.Status.Loading)
        emit(load())
    }

    val state: StateFlow<SharedPlaylistUiState> = combine(status, isSaving) { status, isSaving -> SharedPlaylistUiState(status, isSaving) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), SharedPlaylistUiState())

    fun retry() {
        reloads.value++
    }

    /**
     * Save the shared playlist as a new playlist of the user's own. Its tabs are downloaded in the
     * background like any other playlist's.
     *
     * @param onSaved Called with the new playlist's ID
     */
    fun saveCopy(onSaved: (playlistId: Int) -> Unit) {
        val playlist = (state.value.status as? SharedPlaylistUiState.Status.Loaded)?.playlist ?: return
        if (isSaving.value) return
        isSaving.value = true
        viewModelScope.launch {
            try {
                onSaved(playlists.saveCopy(playlist))
            } finally {
                isSaving.value = false
            }
        }
    }

    private suspend fun load(): SharedPlaylistUiState.Status = try {
        playlists.loadShared(shareId)?.let { SharedPlaylistUiState.Status.Loaded(it) } ?: SharedPlaylistUiState.Status.NotFound
    } catch (ex: CancellationException) {
        throw ex
    } catch (ex: Exception) {
        AppLog.w(TAG, "Couldn't load shared playlist $shareId", ex)
        SharedPlaylistUiState.Status.Error
    }
}
