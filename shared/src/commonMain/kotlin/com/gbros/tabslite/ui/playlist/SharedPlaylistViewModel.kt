package com.gbros.tabslite.ui.playlist

import com.gbros.tabslite.ui.common.UserMessage
import com.gbros.tabslite.ui.common.Message
import com.gbros.tabslite.utilities.AppLog
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.gbros.tabslite.data.AccountRepository
import com.gbros.tabslite.data.PlaylistRepository
import com.gbros.tabslite.data.sync.SharedPlaylist
import com.gbros.tabslite.utilities.ErrorReports
import com.gbros.tabslite.utilities.TAG
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.collectLatest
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

    /**
     * Whether this edition has accounts. Without them only playlists shared with a link open: an
     * invite link's `?invite=` is ignored (no sheet to join), and a playlist shared with people
     * shows [Status.NotFound] (the backend doesn't let a signed-out reader load it), whose text says
     * it may be private.
     */
    val accountsAvailable: Boolean = true,

    /**
     * The user's new playlist, once a copy was saved, for the screen to open once; call
     * [SharedPlaylistViewModel.onSavedCopyOpened] after opening it
     */
    val savedCopyPlaylistId: Int? = null,

    /**
     * A message to show once; call [SharedPlaylistViewModel.onUserMessageShown] when it has been
     */
    val userMessage: UserMessage? = null,
) {
    /**
     * Whether the playlist says a Pro user shared it; without accounts there's no Pro to mention
     */
    val showSharedByPro: Boolean get() = accountsAvailable

    /**
     * The not found message says the playlist may be private (shared with people, which an edition
     * without accounts can't open)
     */
    val notFoundMayBePrivate: Boolean get() = !accountsAvailable

    sealed interface Status {
        data object Loading : Status

        /** The link is wrong, the owner stopped sharing the playlist, or it isn't shared with the user (yet) */
        data object NotFound : Status

        /** The playlist couldn't be loaded, for example while offline */
        data object Error : Status

        /**
         * @property lockedTabIds The playlist's tabs the user can't open: private tabs its owner
         * hasn't shared through it (yet). Only for playlists shared with the user as a member.
         * @property isJoiningTabs Whether the owner's private tabs in it are being joined
         */
        data class Loaded(
            val playlist: SharedPlaylist.Snapshot,
            val lockedTabIds: Set<String> = emptySet(),
            val isJoiningTabs: Boolean = false,
        ) : Status
    }
}

/**
 * A playlist someone shared: with a link, which anyone can open, signed in or not, or with the
 * signed-in user, who joined it with an invite. Opening a playlist shared with the user joins its
 * owner's private tabs in it that they can't read yet.
 */
class SharedPlaylistViewModel(
    private val shareId: String,
    private val playlists: PlaylistRepository,
    private val account: AccountRepository,
) : ViewModel() {

    private val reloads = MutableStateFlow(0)

    private val isSaving = MutableStateFlow(false)

    private val savedCopy = MutableStateFlow<Int?>(null)

    private val userMessage = MutableStateFlow<UserMessage?>(null)

    /**
     * Loaded once for this screen (and again on [retry]), not each time the screen is shown again:
     * it would flash Loading, join the tabs again and fail offline
     */
    private val status = MutableStateFlow<SharedPlaylistUiState.Status>(SharedPlaylistUiState.Status.Loading)

    init {
        viewModelScope.launch {
            reloads.collectLatest {
                status.value = SharedPlaylistUiState.Status.Loading
                val loaded = load()
                status.value = loaded
                if (loaded is SharedPlaylistUiState.Status.Loaded && loaded.playlist.isMember) {
                    status.value = loaded.copy(isJoiningTabs = true)
                    status.value = loaded.copy(lockedTabIds = joinTabs(loaded.playlist))
                }
            }
        }
    }

    val state: StateFlow<SharedPlaylistUiState> = combine(status, isSaving, savedCopy, userMessage) { status, isSaving, savedCopy, message ->
        SharedPlaylistUiState(status, isSaving, account.accountsAvailable, savedCopy, message)
    }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), SharedPlaylistUiState(accountsAvailable = account.accountsAvailable))

    /**
     * Load the playlist again, e.g. after the user joined it
     */
    fun retry() {
        reloads.value++
    }

    /**
     * Save the shared playlist as a new playlist of the user's own. Its tabs are downloaded in the
     * background like any other playlist's. The new playlist's ID is then in
     * [SharedPlaylistUiState.savedCopyPlaylistId]. It's saved even if the screen closes meanwhile.
     */
    fun saveCopy() {
        val playlist = (status.value as? SharedPlaylistUiState.Status.Loaded)?.playlist ?: return
        if (isSaving.value) return
        isSaving.value = true
        playlists.edit {
            try {
                savedCopy.value = saveCopy(playlist)
            } catch (ex: CancellationException) {
                throw ex
            } catch (ex: Exception) {
                userMessage.value = UserMessage(Message.PlaylistSaveFailed, isError = true)
                throw ex // [PlaylistRepository.edit] reports it
            } finally {
                isSaving.value = false
            }
        }
    }

    fun onUserMessageShown() {
        userMessage.value = null
    }

    /**
     * The screen opened [SharedPlaylistUiState.savedCopyPlaylistId]
     */
    fun onSavedCopyOpened() {
        savedCopy.value = null
    }

    private suspend fun load(): SharedPlaylistUiState.Status = try {
        playlists.loadShared(shareId)?.let { SharedPlaylistUiState.Status.Loaded(it) } ?: SharedPlaylistUiState.Status.NotFound
    } catch (ex: CancellationException) {
        throw ex
    } catch (ex: Exception) {
        AppLog.w(TAG, "Couldn't load shared playlist $shareId", ex)
        SharedPlaylistUiState.Status.Error
    }

    /**
     * Join the owner's private tabs in a playlist shared with the user
     *
     * @return the tabs the user still can't open
     */
    private suspend fun joinTabs(playlist: SharedPlaylist.Snapshot): Set<String> = try {
        playlists.joinTabsOf(shareId, playlist)
    } catch (ex: CancellationException) {
        throw ex
    } catch (ex: Exception) {
        // offline: the tabs open from their stored copies, or say they couldn't load
        ErrorReports.unexpected(TAG, "Couldn't join the tabs in shared playlist $shareId", ex, "playlist.join")
        emptySet()
    }
}
