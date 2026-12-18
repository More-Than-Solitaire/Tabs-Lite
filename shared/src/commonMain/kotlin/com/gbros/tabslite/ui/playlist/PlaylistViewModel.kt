package com.gbros.tabslite.ui.playlist

import com.gbros.tabslite.utilities.AppLog
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.gbros.tabslite.ui.common.InviteLinksChoice
import com.gbros.tabslite.ui.common.Message
import com.gbros.tabslite.ui.common.RemovePersonUiState
import com.gbros.tabslite.data.AccountRepository
import com.gbros.tabslite.data.PlaylistRepository
import com.gbros.tabslite.data.playlist.Playlist
import com.gbros.tabslite.data.playlist.PlaylistEntry
import com.gbros.tabslite.data.playlist.PlaylistTab
import com.gbros.tabslite.data.sync.PrivateTabsException
import com.gbros.tabslite.data.sync.ShareException
import com.gbros.tabslite.data.sync.SharedWithPeopleException
import com.gbros.tabslite.data.sync.WriteQueuedException
import com.gbros.tabslite.data.sync.SharingRules
import com.gbros.tabslite.ui.common.message
import com.gbros.tabslite.ui.common.sharingFailureMessage
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.IO
import kotlinx.coroutines.withContext
import com.gbros.tabslite.utilities.FeedbackSender
import com.gbros.tabslite.utilities.Screenshot
import com.gbros.tabslite.utilities.UserFeedback
import com.gbros.tabslite.ui.common.SongSelection
import com.gbros.tabslite.ui.common.SongSelectionUiState
import com.gbros.tabslite.ui.common.UserMessage
import com.gbros.tabslite.utilities.TAG
import com.gbros.tabslite.utilities.UsageMetrics
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

data class PlaylistUiState(
    val title: String = "",
    val description: String = "",
    val songs: List<PlaylistTab> = emptyList(),

    /** The playlist hasn't been read yet, so the screen shows nothing rather than an empty playlist */
    val isLoading: Boolean = false,
    val isPlus: Boolean = false,
    val accountEmail: String? = null,
    val accountsAvailable: Boolean = true,
    val shareLink: String? = null,
    val isUpdatingShare: Boolean = false,
    val shareError: Message? = null,
    val memberCount: Int = 0,
    val inviteLink: String? = null,
    val isCreatingInvite: Boolean = false,

    /** For the screen to send once; call [PlaylistViewModel.onLinkSent] after sending it */
    val linkToSend: String? = null,

    /** Null until loaded */
    val people: List<SharingRules.Access>? = null,
    val isLoadingPeople: Boolean = false,
    val removingMembers: Set<String> = emptySet(),
    val confirmingRemoval: RemovePersonUiState? = null,
    val selection: SongSelectionUiState = SongSelectionUiState(),
    val userMessage: UserMessage? = null,
) {
    val canShare: Boolean get() = accountsAvailable
    val sendsFeedbackByEmail: Boolean get() = !accountsAvailable
    val isEmpty: Boolean get() = !isLoading && songs.isEmpty()
}

class PlaylistViewModel(
    private val playlistId: Int,
    private val playlists: PlaylistRepository,
    private val account: AccountRepository,
    private val feedback: FeedbackSender,
    private val ioDispatcher: CoroutineDispatcher = Dispatchers.IO,
) : ViewModel() {

    private data class ShareProgress(
        val isUpdating: Boolean = false,
        val error: Message? = null,
        val inviteLink: String? = null,
        val isCreatingInvite: Boolean = false,
        val linkToSend: String? = null,
        val people: List<SharingRules.Access>? = null,
        val isLoadingPeople: Boolean = false,
        val removingMembers: Set<String> = emptySet(),
        val confirmingRemoval: RemovePersonUiState? = null,
    )

    private val shareProgress = MutableStateFlow(ShareProgress())

    private val selection = SongSelection(playlists, viewModelScope, excludedPlaylistId = playlistId)
        .also { it.unpickRemovedFrom(playlists.observePlaylistTabs(playlistId)) }

    private val userMessage = MutableStateFlow<UserMessage?>(null)

    private val playlistState = combine(
        playlists.observePlaylist(playlistId),
        playlists.observePlaylistTabs(playlistId),
        account.isPlus,
        combine(playlists.observeShareLink(playlistId), playlists.observeMembers(playlistId)) { link, members -> link to members },
        shareProgress,
    ) { playlist, songs, isPlus, (shareLink, members), share ->
        PlaylistUiState(
            title = playlist?.title.orEmpty(),
            description = playlist?.description.orEmpty(),
            songs = songs,
            isPlus = isPlus,
            accountsAvailable = account.accountsAvailable,
            shareLink = shareLink,
            isUpdatingShare = share.isUpdating,
            shareError = share.error,
            memberCount = members.size,
            inviteLink = share.inviteLink,
            isCreatingInvite = share.isCreatingInvite,
            linkToSend = share.linkToSend,
            people = share.people,
            isLoadingPeople = share.isLoadingPeople,
            removingMembers = share.removingMembers,
            confirmingRemoval = share.confirmingRemoval?.copy(canMakeNewLink = isPlus),
        )
    }

    val state: StateFlow<PlaylistUiState> = combine(playlistState, selection.state, userMessage, account.currentUser) { playlist, selection, message, user ->
        playlist.copy(selection = selection, userMessage = message, accountEmail = user?.email)
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), PlaylistUiState(isLoading = true, accountsAvailable = account.accountsAvailable))

    fun share() = updateShare {
        val link = playlists.share(playlistId)
        shareProgress.update { it.copy(linkToSend = link) }
    }

    fun onLinkSent() {
        shareProgress.update { it.copy(linkToSend = null) }
    }

    fun stopSharing() = updateShare {
        playlists.stopSharing(playlistId)
    }

    fun dismissShareError() {
        shareProgress.update { it.copy(error = null) }
    }

    private fun updateShare(action: suspend () -> Unit) {
        if (shareProgress.value.isUpdating) return
        shareProgress.update { it.copy(isUpdating = true, error = null) }
        viewModelScope.launch {
            try {
                action()
            } catch (ex: WriteQueuedException) {
                // the share sheet already shows the change, which is made once back online
                userMessage.value = UserMessage(Message.SharingQueued)
            } catch (ex: PrivateTabsException) {
                userMessage.value = UserMessage(Message.PrivateTabInSharedPlaylist, isError = true)
            } catch (ex: SharedWithPeopleException) {
                userMessage.value = UserMessage(Message.PlaylistSharedWithPeople, isError = true)
            } catch (ex: ShareException) {
                shareProgress.update { it.copy(error = ex.problem.message()) }
            } finally {
                shareProgress.update { it.copy(isUpdating = false) }
            }
        }
    }

    /** Each tap makes another, so a link can be sent to one person at a time. */
    fun invite() {
        if (shareProgress.value.isCreatingInvite) return
        shareProgress.update { it.copy(isCreatingInvite = true) }
        viewModelScope.launch {
            try {
                val link = playlists.invite(playlistId)
                shareProgress.update { it.copy(isCreatingInvite = false, inviteLink = link, linkToSend = link) }
            } catch (ex: CancellationException) {
                throw ex
            } catch (ex: Exception) {
                val message = sharingFailureMessage(ex, TAG, "Couldn't create an invite to playlist $playlistId", "playlist.invite", Message.InviteFailed)
                shareProgress.update { it.copy(isCreatingInvite = false) }
                userMessage.value = UserMessage(message, isError = true)
            }
        }
    }

    fun loadPeople() {
        if (shareProgress.value.isLoadingPeople) return
        shareProgress.update { it.copy(isLoadingPeople = true) }
        viewModelScope.launch {
            try {
                val people = playlists.peopleWithAccess(playlistId)
                shareProgress.update { it.copy(isLoadingPeople = false, people = people) }
            } catch (ex: CancellationException) {
                throw ex
            } catch (ex: Exception) {
                val message = sharingFailureMessage(ex, TAG, "Couldn't load who has access to playlist $playlistId", "access.list", Message.PeopleLoadFailed)
                shareProgress.update { it.copy(isLoadingPeople = false) }
                userMessage.value = UserMessage(message, isError = true)
            }
        }
    }

    /** Leaves the invite links as they are ([askToRemoveMember] asks first) */
    fun removeMember(uid: String) = removeMember(uid, InviteLinksChoice.Keep)

    fun askToRemoveMember(uid: String) {
        val person = shareProgress.value.people?.firstOrNull { it.uid == uid } ?: return
        if (uid in shareProgress.value.removingMembers) return
        shareProgress.update { it.copy(confirmingRemoval = RemovePersonUiState(person)) }
        viewModelScope.launch {
            val hasLinks = try {
                playlists.hasLiveInvites(playlistId)
            } catch (ex: CancellationException) {
                throw ex
            } catch (ex: Exception) {
                AppLog.w(TAG, "Couldn't check for invites to playlist $playlistId", ex)
                null
            }
            shareProgress.update { p ->
                val asking = p.confirmingRemoval?.takeIf { it.person.uid == uid } ?: return@update p
                p.copy(confirmingRemoval = asking.copy(hasLiveInvites = hasLinks, checkFailed = hasLinks == null))
            }
        }
    }

    fun onRemoveMemberDismissed() {
        shareProgress.update { it.copy(confirmingRemoval = null) }
    }

    fun onRemoveMemberConfirmed(links: InviteLinksChoice) {
        val asking = shareProgress.value.confirmingRemoval ?: return
        shareProgress.update { it.copy(confirmingRemoval = null) }
        removeMember(asking.person.uid, if (asking.hasLiveInvites == true) links else InviteLinksChoice.Keep)
    }

    /**
     * Unless [links] is Keep, the invite links that still work are cancelled first: if removing them then
     * fails, they can't come back while it's tried again.
     */
    private fun removeMember(uid: String, links: InviteLinksChoice) {
        if (uid in shareProgress.value.removingMembers) return
        shareProgress.update { it.copy(removingMembers = it.removingMembers + uid) }
        viewModelScope.launch {
            try {
                // cancelling the links may only reach the server once back online; removing them still goes on
                val linksQueued = links != InviteLinksChoice.Keep && queued { playlists.cancelInviteLinks(playlistId) }
                val removalQueued = queued { playlists.removeMember(playlistId, uid) }
                shareProgress.update { it.copy(removingMembers = it.removingMembers - uid, people = it.people?.filter { person -> person.uid != uid }) }
                if (linksQueued || removalQueued) {
                    // shown as done, which it will be once the device is back online
                    userMessage.value = UserMessage(Message.SharingQueued)
                } else if (links == InviteLinksChoice.Replace) {
                    invite()
                }
            } catch (ex: CancellationException) {
                throw ex
            } catch (ex: Exception) {
                val message = sharingFailureMessage(ex, TAG, "Couldn't remove someone from playlist $playlistId", "access.remove", Message.AccessRemoveFailed)
                shareProgress.update { it.copy(removingMembers = it.removingMembers - uid) }
                userMessage.value = UserMessage(message, isError = true)
            }
        }
    }

    /** Whether [write] only reaches the server once the device is back online ([WriteQueuedException]) */
    private suspend fun queued(write: suspend () -> Unit): Boolean = try {
        write()
        false
    } catch (ex: WriteQueuedException) {
        true
    }

    /** By entry IDs, so it's right even before the state shows an earlier move. */
    fun moveEntry(entryId: Int, targetEntryId: Int, after: Boolean) {
        AppLog.d(TAG, "Moving entry $entryId to ${if (after) "after" else "before"} entry $targetEntryId")
        playlists.edit { moveEntry(entryId, targetEntryId, after) }
    }

    fun entryRemoved(entry: PlaylistEntry) {
        playlists.edit { removeEntry(entry) }
    }

    fun playlistDeleted() {
        playlists.edit { deletePlaylist(playlistId) }
    }

    fun descriptionChanged(newDescription: String) {
        playlists.edit { setDescription(playlistId, newDescription) }
        UsageMetrics.playlistDescriptionChanged(hasDescription = newDescription.isNotBlank())
    }

    fun titleChanged(newTitle: String) {
        playlists.edit { setTitle(playlistId, newTitle) }
    }

    fun toggleSongSelected(entryId: Int) = selection.toggle(entryId)

    fun clearSongSelection() = selection.clear()

    fun chooseSelectionTargetPlaylist(playlist: Playlist) = selection.chooseTarget(playlist)

    fun createSelectionTargetPlaylist(title: String, description: String) = selection.createTarget(title, description)

    fun addSelectedSongsToPlaylist() {
        val state = state.value
        val target = state.selection.targetPlaylist ?: return
        selection.addTo(target, state.songs) { userMessage.value = it }
    }

    fun onUserMessageShown() {
        userMessage.value = null
    }

    fun sendFeedback(message: String, email: String?, screenshot: Screenshot?) {
        if (message.isBlank()) return
        val tags = UserFeedback.tags(signedIn = account.signedInUid.value != null, pro = account.isPlus.value)
        viewModelScope.launch {
            val sent = withContext(ioDispatcher) { feedback.send(UserFeedback(message, email, tags), screenshot) }
            userMessage.value = UserMessage(if (sent) Message.FeedbackSent else Message.FeedbackFailed)
        }
    }
}
