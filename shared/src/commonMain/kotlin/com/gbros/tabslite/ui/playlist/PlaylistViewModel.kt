package com.gbros.tabslite.ui.playlist

import com.gbros.tabslite.utilities.AppLog
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.gbros.tabslite.ui.common.Message
import com.gbros.tabslite.data.AccountRepository
import com.gbros.tabslite.data.PlaylistRepository
import com.gbros.tabslite.data.playlist.Playlist
import com.gbros.tabslite.data.playlist.PlaylistEntry
import com.gbros.tabslite.data.playlist.PlaylistTab
import com.gbros.tabslite.data.sync.PrivateTabsException
import com.gbros.tabslite.data.sync.ShareException
import com.gbros.tabslite.ui.common.SongSelection
import com.gbros.tabslite.ui.common.SongSelectionUiState
import com.gbros.tabslite.ui.common.UserMessage
import com.gbros.tabslite.utilities.ErrorReports
import com.gbros.tabslite.utilities.TAG
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

/**
 * What the playlist screen shows
 */
data class PlaylistUiState(
    val title: String = "",
    val description: String = "",

    /**
     * The playlist's songs, in order
     */
    val songs: List<PlaylistTab> = emptyList(),

    /**
     * Whether the signed in account has Tabs Lite Plus, which sharing needs
     */
    val isPlus: Boolean = false,

    /**
     * The link the playlist is shared at, or null if it isn't shared
     */
    val shareLink: String? = null,

    /**
     * Whether the playlist is being shared or unshared
     */
    val isUpdatingShare: Boolean = false,

    /**
     * The last sharing error to show, or null
     */
    val shareError: String? = null,

    /**
     * The songs picked to add to another playlist
     */
    val selection: SongSelectionUiState = SongSelectionUiState(),

    /**
     * A message to show the user (cleared once shown)
     */
    val userMessage: UserMessage? = null,
)

/**
 * One of the user's playlists: its songs, title and description, and sharing it
 */
class PlaylistViewModel(
    private val playlistId: Int,
    private val playlists: PlaylistRepository,
    account: AccountRepository,
) : ViewModel() {

    private data class ShareProgress(val isUpdating: Boolean = false, val error: String? = null)

    private val shareProgress = MutableStateFlow(ShareProgress())

    private val selection = SongSelection(playlists, viewModelScope, excludedPlaylistId = playlistId)

    private val userMessage = MutableStateFlow<UserMessage?>(null)

    private val playlistState = combine(
        playlists.observePlaylist(playlistId),
        playlists.observePlaylistTabs(playlistId),
        account.isPlus,
        playlists.observeShareLink(playlistId),
        shareProgress,
    ) { playlist, songs, isPlus, shareLink, share ->
        PlaylistUiState(
            title = playlist?.title.orEmpty(),
            description = playlist?.description.orEmpty(),
            songs = songs,
            isPlus = isPlus,
            shareLink = shareLink,
            isUpdatingShare = share.isUpdating,
            shareError = share.error,
        )
    }

    val state: StateFlow<PlaylistUiState> = combine(playlistState, selection.state, userMessage) { playlist, selection, message ->
        playlist.copy(selection = selection, userMessage = message)
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), PlaylistUiState())

    //#region sharing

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
        shareProgress.update { it.copy(error = null) }
    }

    private fun updateShare(action: suspend () -> Unit) {
        if (shareProgress.value.isUpdating) return
        shareProgress.value = ShareProgress(isUpdating = true)
        viewModelScope.launch {
            try {
                action()
                shareProgress.value = ShareProgress()
            } catch (ex: PrivateTabsException) {
                shareProgress.value = ShareProgress()
                userMessage.value = UserMessage(Message.PrivateTabInSharedPlaylist, isError = true)
            } catch (ex: ShareException) {
                shareProgress.value = ShareProgress(error = ex.message)
            }
        }
    }

    //#endregion

    //#region editing

    /**
     * Move the song at [fromIndex] to [toIndex]
     */
    fun reorderPlaylistEntry(fromIndex: Int, toIndex: Int) {
        val songs = state.value.songs
        val moving = songs.getOrNull(fromIndex)
        val target = songs.getOrNull(toIndex)
        if (moving == null || target == null) {
            ErrorReports.problem(TAG, "Can't move song $fromIndex to $toIndex in a playlist of ${songs.size}", "playlist.move")
            return
        }
        AppLog.d(TAG, "Moving ${moving.tab.songName} to ${if (toIndex > fromIndex) "after" else "before"} ${target.tab.songName}")
        playlists.edit { moveEntry(moving.entry, target.entry, after = toIndex > fromIndex) }
    }

    fun entryRemoved(entry: PlaylistEntry) {
        playlists.edit { removeEntry(entry) }
    }

    /**
     * Delete the playlist and its entries
     */
    fun playlistDeleted() {
        playlists.edit { deletePlaylist(playlistId) }
    }

    fun descriptionChanged(newDescription: String) {
        playlists.edit { setDescription(playlistId, newDescription) }
    }

    fun titleChanged(newTitle: String) {
        playlists.edit { setTitle(playlistId, newTitle) }
    }

    //#endregion

    //#region adding songs to another playlist

    fun toggleSongSelected(entryId: Int) = selection.toggle(entryId)

    fun clearSongSelection() = selection.clear()

    fun chooseSelectionTargetPlaylist(playlist: Playlist) = selection.chooseTarget(playlist)

    fun createSelectionTargetPlaylist(title: String, description: String) = selection.createTarget(title, description)

    /**
     * Add the picked songs to the playlist chosen for them, in this playlist's order
     */
    fun addSelectedSongsToPlaylist() {
        val state = state.value
        val target = state.selection.targetPlaylist ?: return
        selection.addTo(target, state.songs)
        userMessage.value = UserMessage(Message.SongsAddedToPlaylist, listOf(target.title))
    }

    fun onUserMessageShown() {
        userMessage.value = null
    }

    //#endregion
}
