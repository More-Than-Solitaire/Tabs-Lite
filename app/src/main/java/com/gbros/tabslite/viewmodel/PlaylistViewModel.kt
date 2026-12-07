package com.gbros.tabslite.viewmodel

import android.util.Log
import androidx.lifecycle.LiveData
import androidx.lifecycle.MutableLiveData
import androidx.lifecycle.ViewModel
import androidx.lifecycle.asLiveData
import androidx.lifecycle.map
import androidx.lifecycle.viewModelScope
import com.gbros.tabslite.data.AccountRepository
import com.gbros.tabslite.data.PlaylistRepository
import com.gbros.tabslite.data.playlist.PlaylistEntry
import com.gbros.tabslite.data.playlist.Playlist
import com.gbros.tabslite.data.sync.ShareException
import com.gbros.tabslite.data.playlist.PlaylistTab
import com.gbros.tabslite.utilities.TAG
import com.gbros.tabslite.view.playlists.IPlaylistViewState
import dagger.assisted.Assisted
import dagger.assisted.AssistedFactory
import dagger.assisted.AssistedInject
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch

@HiltViewModel(assistedFactory = PlaylistViewModel.PlaylistViewModelFactory::class)
class PlaylistViewModel
@AssistedInject constructor(
    @Assisted private val playlistId: Int,
    @Assisted private val playlists: PlaylistRepository,
    @Assisted private val account: AccountRepository,
    @Assisted private val ioDispatcher: CoroutineDispatcher = Dispatchers.IO,
) : ViewModel(), IPlaylistViewState {

    //#region dependency injection factory

    @AssistedFactory
    interface PlaylistViewModelFactory {
        fun create(playlistId: Int, playlists: PlaylistRepository, account: AccountRepository, ioDispatcher: CoroutineDispatcher = Dispatchers.IO): PlaylistViewModel
    }

    //#endregion

    //#region private data

    private val playlist: LiveData<Playlist?> = playlists.observePlaylist(playlistId)

    //#endregion

    //#region view state

    /**
     * The title of the playlist to display
     */
    override val title: LiveData<String> = playlist.map { p -> p?.title ?: "" }

    /**
     * The description of the playlist to display
     */
    override val description: LiveData<String> = playlist.map { p -> p?.description ?: "" }

    /**
     * The ordered list of songs in the playlist
     */
    override val songs: LiveData<List<PlaylistTab>> = playlists.observePlaylistTabs(playlistId)

    override val isPlus: LiveData<Boolean> = account.isPlus.asLiveData()

    override val shareLink: LiveData<String?> = playlists.observeShareLink(playlistId).asLiveData()

    override val isUpdatingShare = MutableLiveData(false)

    override val shareError = MutableLiveData<String?>(null)

    //#endregion

    //#region public methods

    /**
     * Publish the playlist, or get its link if it's already shared
     *
     * @param onShared Called with the link once the playlist is shared
     */
    fun share(onShared: (link: String) -> Unit) = updateShare {
        onShared(playlists.share(playlistId))
    }

    /**
     * Stop sharing the playlist, so its link stops working
     */
    fun stopSharing() = updateShare {
        playlists.stopSharing(playlistId)
    }

    fun dismissShareError() {
        shareError.value = null
    }

    private fun updateShare(action: suspend () -> Unit) {
        if (isUpdatingShare.value == true) return
        isUpdatingShare.value = true
        shareError.value = null
        viewModelScope.launch {
            try {
                action()
            } catch (ex: ShareException) {
                shareError.value = ex.message
            } finally {
                isUpdatingShare.value = false
            }
        }
    }

    /**
     * Rearrange playlist entries
     */
    fun reorderPlaylistEntry(fromIndex: Int, toIndex: Int) {
        val currentSongs = songs.value
        if (currentSongs != null) {
            CoroutineScope(ioDispatcher).launch {
                Log.d(TAG, "Moving ${currentSongs[fromIndex].tab.songName} to ${if (toIndex > fromIndex) "after" else "before"} ${currentSongs[toIndex].tab.songName}")
                playlists.moveEntry(currentSongs[fromIndex].entry, currentSongs[toIndex].entry, after = toIndex > fromIndex)
            }

        } else {
            Log.e(TAG, "Attempting to reorder songs in an uninitialized song list")
        }
    }

    /**
     * Remove an entry from the playlist
     */
    fun entryRemoved(entry: PlaylistEntry) {
        CoroutineScope(ioDispatcher).launch {
            playlists.removeEntry(entry)
        }
    }

    /**
     * Delete the playlist and all playlist entries for this playlist from the database
     */
    fun playlistDeleted() {
        CoroutineScope(ioDispatcher).launch {
            playlists.deletePlaylist(playlistId)
        }
    }

    /**
     * Update playlist description
     */
    fun descriptionChanged(newDescription: String) {
        CoroutineScope(ioDispatcher).launch {
            playlists.setDescription(playlistId, newDescription)
        }
    }

    /**
     * Update playlist title
     */
    fun titleChanged(newTitle: String) {
        CoroutineScope(ioDispatcher).launch {
            playlists.setTitle(playlistId, newTitle)
        }
    }

    //#endregion
}