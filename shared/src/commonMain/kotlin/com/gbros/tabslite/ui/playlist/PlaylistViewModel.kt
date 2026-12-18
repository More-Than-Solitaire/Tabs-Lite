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
     * Whether the playlist hasn't been read yet, so the screen shows nothing rather than an empty
     * playlist
     */
    val isLoading: Boolean = false,

    /**
     * Whether the signed in account has Tabs Lite Pro, which sharing needs
     */
    val isPlus: Boolean = false,

    /**
     * The signed in account's email address, to fill in the feedback form with, or null
     */
    val accountEmail: String? = null,

    /**
     * Whether this edition has accounts. Without them the playlist can't be shared, so Share is
     * hidden.
     */
    val accountsAvailable: Boolean = true,

    /**
     * The link the playlist is shared at, or null if it isn't shared
     */
    val shareLink: String? = null,

    /**
     * Whether the playlist is being shared or unshared
     */
    val isUpdatingShare: Boolean = false,

    /**
     * The last sharing error to show, or null. Text rather than a [Message]: it's what the
     * [ShareException] said, which the share sheet shows as it is.
     */
    val shareError: Message? = null,

    /**
     * How many people the playlist is shared with
     */
    val memberCount: Int = 0,

    /**
     * The invite link made on this screen, once it's made
     */
    val inviteLink: String? = null,

    /**
     * Whether an invite link is being made
     */
    val isCreatingInvite: Boolean = false,

    /**
     * A link just made (the playlist's share link or an invite) for the screen to send, once;
     * call [PlaylistViewModel.onLinkSent] after sending it
     */
    val linkToSend: String? = null,

    /**
     * Who the playlist is shared with, with the name each chose; null until loaded
     */
    val people: List<SharingRules.Access>? = null,
    val isLoadingPeople: Boolean = false,

    /**
     * The uids of the people being removed
     */
    val removingMembers: Set<String> = emptySet(),

    /**
     * Asking before removing someone, or null
     */
    val confirmingRemoval: RemovePersonUiState? = null,

    /**
     * The songs picked to add to another playlist
     */
    val selection: SongSelectionUiState = SongSelectionUiState(),

    /**
     * A message to show the user (cleared once shown)
     */
    val userMessage: UserMessage? = null,
) {
    /**
     * Whether the playlist has a Share button; playlists can't be shared without accounts
     */
    val canShare: Boolean get() = accountsAvailable

    /**
     * Whether Send feedback is an email to support (without accounts) rather than the feedback form
     */
    val sendsFeedbackByEmail: Boolean get() = !accountsAvailable

    /**
     * Whether the playlist has been read and has no songs
     */
    val isEmpty: Boolean get() = !isLoading && songs.isEmpty()
}

/**
 * One of the user's playlists: its songs, title and description, and sharing it
 */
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

    //#region sharing

    /**
     * Publish the playlist, or get its link if it's already shared. The link is then in
     * [PlaylistUiState.linkToSend].
     */
    fun share() = updateShare {
        val link = playlists.share(playlistId)
        shareProgress.update { it.copy(linkToSend = link) }
    }

    /**
     * The screen sent [PlaylistUiState.linkToSend]
     */
    fun onLinkSent() {
        shareProgress.update { it.copy(linkToSend = null) }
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
        shareProgress.update { it.copy(isUpdating = true, error = null) }
        viewModelScope.launch {
            // sharing reports every failure as a ShareException, so nothing else needs catching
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

    //#endregion

    //#region sharing with people

    /**
     * Make a new invite link to the playlist (Pro). Each tap makes another, so a link can be sent to
     * one person at a time. The link is then in [PlaylistUiState.linkToSend] too, to send it.
     */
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

    /**
     * Load who the playlist is shared with
     */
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

    /**
     * Stop sharing the playlist with the person with [uid] right away, leaving the invite links as
     * they are ([askToRemoveMember] asks first)
     */
    fun removeMember(uid: String) = removeMember(uid, InviteLinksChoice.Keep)

    /**
     * Ask before removing the person with [uid], checking for invite links that still work:
     * [PlaylistUiState.confirmingRemoval]
     */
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

    /**
     * Don't remove the person [askToRemoveMember] asked about
     */
    fun onRemoveMemberDismissed() {
        shareProgress.update { it.copy(confirmingRemoval = null) }
    }

    /**
     * Remove the person [askToRemoveMember] asked about, doing [links] with the invite links that
     * still work
     */
    fun onRemoveMemberConfirmed(links: InviteLinksChoice) {
        val asking = shareProgress.value.confirmingRemoval ?: return
        shareProgress.update { it.copy(confirmingRemoval = null) }
        removeMember(asking.person.uid, if (asking.hasLiveInvites == true) links else InviteLinksChoice.Keep)
    }

    /**
     * Stop sharing the playlist with the person with [uid], and the private tabs in it they joined
     * through it. With [links] [InviteLinksChoice.Cancel] or [InviteLinksChoice.Replace], the invite
     * links that still work are cancelled first, as the website does: if removing them then fails,
     * they can't come back while it's tried again.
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

    /**
     * Run [write]
     *
     * @return whether it only reaches the server once the device is back online ([WriteQueuedException])
     */
    private suspend fun queued(write: suspend () -> Unit): Boolean = try {
        write()
        false
    } catch (ex: WriteQueuedException) {
        true
    }

    //#endregion

    //#region editing

    /**
     * Move the song in the entry with [entryId] to just after the one in [targetEntryId] if
     * [after], otherwise to just before it. By entry IDs, so it's right even before the state shows
     * an earlier move.
     */
    fun moveEntry(entryId: Int, targetEntryId: Int, after: Boolean) {
        AppLog.d(TAG, "Moving entry $entryId to ${if (after) "after" else "before"} entry $targetEntryId")
        playlists.edit { moveEntry(entryId, targetEntryId, after) }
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
        UsageMetrics.playlistDescriptionChanged(hasDescription = newDescription.isNotBlank())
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
        selection.addTo(target, state.songs) { userMessage.value = it }
    }

    fun onUserMessageShown() {
        userMessage.value = null
    }

    /**
     * Send the feedback the user wrote in the menu's Send feedback form, with [screenshot] of this
     * screen if they kept it
     */
    fun sendFeedback(message: String, email: String?, screenshot: Screenshot?) {
        if (message.isBlank()) return
        val tags = UserFeedback.tags(signedIn = account.signedInUid.value != null, pro = account.isPlus.value)
        viewModelScope.launch {
            val sent = withContext(ioDispatcher) { feedback.send(UserFeedback(message, email, tags), screenshot) }
            userMessage.value = UserMessage(if (sent) Message.FeedbackSent else Message.FeedbackFailed)
        }
    }

    //#endregion
}
