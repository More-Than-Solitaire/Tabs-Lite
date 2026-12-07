package com.gbros.tabslite.viewmodel

import android.util.Log
import androidx.lifecycle.LiveData
import androidx.lifecycle.MutableLiveData
import androidx.lifecycle.ViewModel
import androidx.lifecycle.asLiveData
import androidx.lifecycle.viewModelScope
import com.gbros.tabslite.data.AccountRepository
import com.gbros.tabslite.data.PlaylistRepository
import com.gbros.tabslite.utilities.TAG
import com.gbros.tabslite.view.sharedplaylist.ISharedPlaylistViewState
import com.gbros.tabslite.view.sharedplaylist.SharedPlaylistState
import dagger.assisted.Assisted
import dagger.assisted.AssistedFactory
import dagger.assisted.AssistedInject
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.transformLatest
import kotlinx.coroutines.launch

@OptIn(ExperimentalCoroutinesApi::class)
@HiltViewModel(assistedFactory = SharedPlaylistViewModel.SharedPlaylistViewModelFactory::class)
class SharedPlaylistViewModel
@AssistedInject constructor(
    @Assisted private val shareId: String,
    @Assisted private val playlists: PlaylistRepository,
    @Assisted private val account: AccountRepository
) : ViewModel(), ISharedPlaylistViewState {

    //#region dependency injection factory

    @AssistedFactory
    interface SharedPlaylistViewModelFactory {
        fun create(shareId: String, playlists: PlaylistRepository, account: AccountRepository): SharedPlaylistViewModel
    }

    //#endregion

    private val reloads = MutableStateFlow(0)

    //#region view state

    override val state: LiveData<SharedPlaylistState> =
        combine(account.currentUser.map { it?.uid }.distinctUntilChanged(), account.isPlus, reloads) { uid, plus, _ -> uid to plus }
            .transformLatest { (uid, plus) ->
                when {
                    uid == null -> emit(SharedPlaylistState.NeedsSignIn)
                    !plus -> emit(SharedPlaylistState.NeedsPlus)
                    else -> {
                        emit(SharedPlaylistState.Loading)
                        emit(load())
                    }
                }
            }
            .asLiveData()

    override val isSaving = MutableLiveData(false)

    //#endregion

    //#region actions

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
        val playlist = (state.value as? SharedPlaylistState.Loaded)?.playlist ?: return
        if (isSaving.value == true) return
        isSaving.value = true
        viewModelScope.launch {
            try {
                onSaved(playlists.saveCopy(playlist))
            } finally {
                isSaving.value = false
            }
        }
    }

    //#endregion

    private suspend fun load(): SharedPlaylistState = try {
        playlists.loadShared(shareId)?.let { SharedPlaylistState.Loaded(it) } ?: SharedPlaylistState.NotFound
    } catch (ex: CancellationException) {
        throw ex
    } catch (ex: Exception) {
        Log.w(TAG, "Couldn't load shared playlist $shareId", ex)
        SharedPlaylistState.Error
    }
}
