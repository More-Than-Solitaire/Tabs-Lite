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

/** What the shared playlist screen shows */
data class SharedPlaylistUiState(
    /** Whether the playlist is loading, loaded or couldn't be loaded */
    val status: Status = Status.Loading,
    /** Whether a copy of the playlist is being saved */
    val isSaving: Boolean = false,

    /**
     * Without accounts a playlist shared with people shows [Status.NotFound], since the backend
     * doesn't let a signed-out reader load it.
     */
    val accountsAvailable: Boolean = true,

    /** Whether this edition has Pro */
    val proAvailable: Boolean = true,

    /** For the screen to open once; call [SharedPlaylistViewModel.onSavedCopyOpened] after opening it */
    val savedCopyPlaylistId: Int? = null,

    /** Call [SharedPlaylistViewModel.onUserMessageShown] once it has been shown */
    val userMessage: UserMessage? = null,
) {
    /** An edition without Pro doesn't mention it */
    val showSharedByPro: Boolean get() = proAvailable

    /** A playlist shared with people can't be opened by an edition without accounts */
    val notFoundMayBePrivate: Boolean get() = !accountsAvailable

    /** Where loading the shared playlist stands */
    sealed interface Status {
        /** The playlist is being loaded */
        data object Loading : Status

        /** The link is wrong, the owner stopped sharing the playlist, or it isn't shared with the user (yet) */
        data object NotFound : Status

        /** The playlist couldn't be loaded, for example while offline */
        data object Error : Status

        /** The playlist was loaded */
        data class Loaded(
            /** The shared playlist as it was loaded */
            val playlist: SharedPlaylist.Snapshot,
            /** Private tabs its owner hasn't shared through it (yet); only for playlists shared with the user as a member */
            val lockedTabIds: Set<String> = emptySet(),
            /** Whether the owner's private tabs in it are being joined; only for playlists shared with the user as a member */
            val isJoiningTabs: Boolean = false,
        ) : Status
    }
}

/** A playlist someone shared; for a member, loading it joins the owner's private tabs in it */
class SharedPlaylistViewModel(
    /** The ID the playlist is shared under */
    private val shareId: String,
    /** Loads the shared playlist, joins its tabs and saves copies of it */
    private val playlists: PlaylistRepository,
    /** Says whether this edition has accounts */
    private val account: AccountRepository,
) : ViewModel() {

    /** Goes up on each [retry], which loads the playlist again */
    private val reloads = MutableStateFlow(0)

    /** Whether a copy of the playlist is being saved */
    private val isSaving = MutableStateFlow(false)

    /** The ID of the copy just saved, for the screen to open once, or null */
    private val savedCopy = MutableStateFlow<Int?>(null)

    /** A message to show the user, or null once shown */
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

    /** What the shared playlist screen shows */
    val state: StateFlow<SharedPlaylistUiState> = combine(status, isSaving, savedCopy, userMessage) { status, isSaving, savedCopy, message ->
        SharedPlaylistUiState(status, isSaving, account.accountsAvailable, account.proAvailable, savedCopy, message)
    }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), SharedPlaylistUiState(accountsAvailable = account.accountsAvailable, proAvailable = account.proAvailable))

    /** Loads the playlist again */
    fun retry() {
        reloads.value++
    }

    /** It's saved even if the screen closes meanwhile. */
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

    /** Called once the screen has shown the user message, so it isn't shown again */
    fun onUserMessageShown() {
        userMessage.value = null
    }

    /** The screen opened [SharedPlaylistUiState.savedCopyPlaylistId], so it isn't opened again */
    fun onSavedCopyOpened() {
        savedCopy.value = null
    }

    /** Loads the playlist: [SharedPlaylistUiState.Status.NotFound] if there's no such shared playlist, Error if loading failed */
    private suspend fun load(): SharedPlaylistUiState.Status = try {
        playlists.loadShared(shareId)?.let { SharedPlaylistUiState.Status.Loaded(it) } ?: SharedPlaylistUiState.Status.NotFound
    } catch (ex: CancellationException) {
        throw ex
    } catch (ex: Exception) {
        AppLog.w(TAG, "Couldn't load shared playlist $shareId", ex)
        SharedPlaylistUiState.Status.Error
    }

    /** Returns the tabs the user still can't open */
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
