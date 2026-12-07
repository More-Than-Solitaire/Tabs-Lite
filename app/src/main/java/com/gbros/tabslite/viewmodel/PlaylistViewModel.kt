package com.gbros.tabslite.viewmodel

import android.util.Log
import androidx.lifecycle.LiveData
import androidx.lifecycle.MutableLiveData
import androidx.lifecycle.ViewModel
import androidx.lifecycle.asFlow
import androidx.lifecycle.asLiveData
import androidx.lifecycle.map
import androidx.lifecycle.viewModelScope
import com.gbros.tabslite.data.AccountRepository
import com.gbros.tabslite.data.DataAccess
import com.gbros.tabslite.data.playlist.PlaylistEntry
import com.gbros.tabslite.data.playlist.Playlist
import com.gbros.tabslite.data.sync.SharedPlaylist
import com.gbros.tabslite.data.playlist.PlaylistTab
import com.gbros.tabslite.utilities.PlaylistShareManager
import com.gbros.tabslite.utilities.TAG
import com.gbros.tabslite.view.playlists.IPlaylistViewState
import dagger.assisted.Assisted
import dagger.assisted.AssistedFactory
import dagger.assisted.AssistedInject
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch

@OptIn(ExperimentalCoroutinesApi::class)
@HiltViewModel(assistedFactory = PlaylistViewModel.PlaylistViewModelFactory::class)
class PlaylistViewModel
@AssistedInject constructor(
    @Assisted private val playlistId: Int,
    @Assisted private val dataAccess: DataAccess,
    @Assisted private val account: AccountRepository,
    @Assisted private val ioDispatcher: CoroutineDispatcher = Dispatchers.IO,
) : ViewModel(), IPlaylistViewState {

    //#region dependency injection factory

    @AssistedFactory
    interface PlaylistViewModelFactory {
        fun create(playlistId: Int, dataAccess: DataAccess, account: AccountRepository, ioDispatcher: CoroutineDispatcher = Dispatchers.IO): PlaylistViewModel
    }

    //#endregion

    //#region private data

    private val playlist: LiveData<Playlist?> = dataAccess.getLivePlaylist(playlistId)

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
    override val songs: LiveData<List<PlaylistTab>> = dataAccess.getSortedPlaylistTabs(playlistId)

    override val isPlus: LiveData<Boolean> = account.isPlus.asLiveData()

    override val shareLink: LiveData<String?> = playlist.asFlow()
        .map { p -> p?.syncId }
        .distinctUntilChanged()
        .flatMapLatest { syncId -> if (syncId == null) flowOf(null) else PlaylistShareManager.shareIdFor(syncId) }
        .map { shareId -> shareId?.let(SharedPlaylist::link) }
        .asLiveData()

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
        onShared(PlaylistShareManager.share(dataAccess, playlistId))
    }

    /**
     * Stop sharing the playlist, so its link stops working
     */
    fun stopSharing() = updateShare {
        PlaylistShareManager.stopSharing(dataAccess.getPlaylist(playlistId).syncId)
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
            } catch (ex: PlaylistShareManager.ShareException) {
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
                entryMoved(currentSongs[fromIndex].entry, currentSongs[toIndex].entry, toIndex > fromIndex)
            }

        } else {
            Log.e(TAG, "Attempting to reorder songs in an uninitialized song list")
        }
    }

    /**
     * Rearrange playlist entries
     */
    private suspend fun entryMoved(src: PlaylistEntry, dest: PlaylistEntry, moveAfter: Boolean) {
        if (moveAfter) {
            dataAccess.moveEntryAfter(src, dest)
        } else {
            dataAccess.moveEntryBefore(src, dest)
        }
    }

    /**
     * Remove an entry from the playlist
     */
    fun entryRemoved(entry: PlaylistEntry) {
        CoroutineScope(ioDispatcher).launch {
            dataAccess.removeEntryFromPlaylist(entry)
        }
    }

    /**
     * Delete the playlist and all playlist entries for this playlist from the database
     */
    fun playlistDeleted() {
        CoroutineScope(ioDispatcher).launch {
            dataAccess.deletePlaylist(playlistId)
        }
    }

    /**
     * Update playlist description
     */
    fun descriptionChanged(newDescription: String) {
        CoroutineScope(ioDispatcher).launch {
            dataAccess.updateDescription(playlistId = playlistId, newDescription = newDescription)
        }
    }

    /**
     * Update playlist title
     */
    fun titleChanged(newTitle: String) {
        CoroutineScope(ioDispatcher).launch {
            dataAccess.updateTitle(playlistId = playlistId, newTitle = newTitle)
        }
    }

    //#endregion
}