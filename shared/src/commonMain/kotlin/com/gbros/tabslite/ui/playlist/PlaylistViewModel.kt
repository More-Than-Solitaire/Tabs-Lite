package com.gbros.tabslite.ui.playlist

import com.gbros.tabslite.utilities.AppLog
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.gbros.tabslite.ui.common.InviteLinksChoice
import com.gbros.tabslite.ui.common.Message
import com.gbros.tabslite.ui.common.RemovePersonUiState
import com.gbros.tabslite.data.AccountRepository
import com.gbros.tabslite.data.PlaylistRepository
import com.gbros.tabslite.data.ReviewResponseRepository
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

/** What the playlist screen shows */
data class PlaylistUiState(
    /** The playlist's title; empty until read */
    val title: String = "",
    /** The playlist's description; empty until read or if it has none */
    val description: String = "",
    /** The playlist's songs, in order */
    val songs: List<PlaylistTab> = emptyList(),

    /** The playlist hasn't been read yet, so the screen shows nothing rather than an empty playlist */
    val isLoading: Boolean = false,
    /** Whether the signed in account has Tabs Lite Pro now, which sharing needs */
    val isPlus: Boolean = false,
    /** The signed in account's email address, to fill in the feedback form with, or null if signed out */
    val accountEmail: String? = null,
    /** Whether this edition has accounts */
    val accountsAvailable: Boolean = true,
    /** Whether this edition has Pro */
    val proAvailable: Boolean = true,
    /** The link the playlist is shared at, or null if it isn't shared with a link */
    val shareLink: String? = null,
    /** Whether the playlist is being shared or unshared */
    val isUpdatingShare: Boolean = false,
    /** The last sharing error to show, or null */
    val shareError: Message? = null,
    /** How many people the playlist is shared with */
    val memberCount: Int = 0,
    /** The last invite link made on this screen, or null if none has been made */
    val inviteLink: String? = null,
    /** Whether an invite link is being made */
    val isCreatingInvite: Boolean = false,

    /** For the screen to send once; call [PlaylistViewModel.onLinkSent] after sending it */
    val linkToSend: String? = null,

    /** Null until loaded */
    val people: List<SharingRules.Access>? = null,
    /** Whether [people] is being loaded */
    val isLoadingPeople: Boolean = false,
    /** Why [people] couldn't be loaded, or null; [PlaylistViewModel.loadPeople] tries again */
    val peopleError: Message? = null,
    /** The uids of the people being removed */
    val removingMembers: Set<String> = emptySet(),
    /** Asking before removing someone, or null */
    val confirmingRemoval: RemovePersonUiState? = null,
    /** The songs picked from the playlist */
    val selection: SongSelectionUiState = SongSelectionUiState(),
    /** The tabs moderators answered about that the user hasn't seen the answer to, which the list marks */
    val newResponseTabIds: Set<String> = emptySet(),
    /** A message to show the user, or null; cleared once shown */
    val userMessage: UserMessage? = null,
) {
    /** Whether the playlist has a Share button; sharing is a Pro feature, so an edition without Pro has none */
    val canShare: Boolean get() = proAvailable
    /** Whether Send feedback is an email (without accounts) rather than the feedback form */
    val sendsFeedbackByEmail: Boolean get() = !accountsAvailable
    /** Whether the playlist has been read and has no songs */
    val isEmpty: Boolean get() = !isLoading && songs.isEmpty()
}

/** One of the user's playlists: its songs, title and description, and sharing it */
class PlaylistViewModel(
    /** The playlist shown */
    private val playlistId: Int,
    /** The playlist, its songs and sharing it */
    private val playlists: PlaylistRepository,
    /** The signed in account, for its Pro status and email */
    private val account: AccountRepository,
    /** Sends the feedback the user writes in the menu */
    private val feedback: FeedbackSender,
    /** What moderators answered about the user's tabs and fixes */
    reviews: ReviewResponseRepository,
    /** Where feedback is sent, which blocks */
    private val ioDispatcher: CoroutineDispatcher = Dispatchers.IO,
) : ViewModel() {

    /** The sharing work in progress and its results, which [state] shows */
    private data class ShareProgress(
        /** Whether the playlist is being shared or unshared */
        val isUpdating: Boolean = false,
        /** The last sharing error to show, or null */
        val error: Message? = null,
        /** The last invite link made, or null */
        val inviteLink: String? = null,
        /** Whether an invite link is being made */
        val isCreatingInvite: Boolean = false,
        /** A link just made, for the screen to send once, or null */
        val linkToSend: String? = null,
        /** Who the playlist is shared with; null until loaded */
        val people: List<SharingRules.Access>? = null,
        /** Whether [people] is being loaded */
        val isLoadingPeople: Boolean = false,
        /** Why [people] couldn't be loaded, or null */
        val peopleError: Message? = null,
        /** The uids of the people being removed */
        val removingMembers: Set<String> = emptySet(),
        /** Asking before removing someone, or null */
        val confirmingRemoval: RemovePersonUiState? = null,
    )

    /** The sharing work in progress and its results */
    private val shareProgress = MutableStateFlow(ShareProgress())

    /** The songs picked from the playlist, which can be added to any other one */
    private val selection = SongSelection(playlists, viewModelScope, excludedPlaylistId = playlistId)
        .also { it.unpickRemovedFrom(playlists.observePlaylistTabs(playlistId)) }

    /** A message to show the user, or null once shown */
    private val userMessage = MutableStateFlow<UserMessage?>(null)

    /** The playlist and sharing, before the selection, message and email are added */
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
            proAvailable = account.proAvailable,
            shareLink = shareLink,
            isUpdatingShare = share.isUpdating,
            shareError = share.error,
            memberCount = members.size,
            inviteLink = share.inviteLink,
            isCreatingInvite = share.isCreatingInvite,
            linkToSend = share.linkToSend,
            people = share.people,
            isLoadingPeople = share.isLoadingPeople,
            peopleError = share.peopleError,
            removingMembers = share.removingMembers,
            confirmingRemoval = share.confirmingRemoval?.copy(canMakeNewLink = isPlus),
        )
    }

    /** What the playlist screen shows */
    val state: StateFlow<PlaylistUiState> = combine(
        playlistState,
        combine(selection.state, playlists.observeFavoriteTabIds(), ::Pair),
        userMessage,
        account.currentUser,
        reviews.unreadTabIds,
    ) { playlist, (picked, favoriteTabIds), message, user, newResponses ->
        val selection = picked.withOptions(playlist.songs, removable = playlist.songs, favoriteTabIds)
        playlist.copy(newResponseTabIds = newResponses, selection = selection, userMessage = message, accountEmail = user?.email)
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), PlaylistUiState(isLoading = true, accountsAvailable = account.accountsAvailable, proAvailable = account.proAvailable))

    /** Shares the playlist with a link, or gets its link if it's already shared; the link is then in [PlaylistUiState.linkToSend] */
    fun share() = updateShare(Message.PlaylistShareFailed) {
        val link = playlists.share(playlistId)
        shareProgress.update { it.copy(linkToSend = link) }
        account.onProFeatureUsed()
    }

    /** The screen sent [PlaylistUiState.linkToSend], so it isn't sent again */
    fun onLinkSent() {
        shareProgress.update { it.copy(linkToSend = null) }
    }

    /** Stops sharing the playlist with a link */
    fun stopSharing() = updateShare(Message.PlaylistUnshareFailed) {
        playlists.stopSharing(playlistId)
    }

    /** Clears [PlaylistUiState.shareError] */
    fun dismissShareError() {
        shareProgress.update { it.copy(error = null) }
    }

    /** Runs [action] unless a share or unshare is already running, showing what went wrong if it fails ([failed] if it's unexpected) */
    private fun updateShare(failed: Message, action: suspend () -> Unit) {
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
            } catch (ex: CancellationException) {
                throw ex
            } catch (ex: Exception) {
                // e.g. the playlist was deleted on another device while it was open here
                val message = sharingFailureMessage(ex, TAG, "Couldn't change how playlist $playlistId is shared", "playlist.share", failed)
                shareProgress.update { it.copy(error = message) }
            } finally {
                shareProgress.update { it.copy(isUpdating = false) }
            }
        }
    }

    /** Each tap makes another, so a link can be sent to one person at a time. */
    fun invite() {
        if (shareProgress.value.isCreatingInvite) return
        shareProgress.update { it.copy(isCreatingInvite = true) }
        userMessage.value = null  // the share dialog shows the last try's error until now
        viewModelScope.launch {
            try {
                val link = playlists.invite(playlistId)
                shareProgress.update { it.copy(isCreatingInvite = false, inviteLink = link, linkToSend = link) }
                account.onProFeatureUsed()
            } catch (ex: CancellationException) {
                throw ex
            } catch (ex: Exception) {
                val message = sharingFailureMessage(ex, TAG, "Couldn't create an invite to playlist $playlistId", "playlist.invite", Message.InviteFailed)
                shareProgress.update { it.copy(isCreatingInvite = false) }
                userMessage.value = UserMessage(message, isError = true)
            }
        }
    }

    /** Loads who the playlist is shared with into [PlaylistUiState.people] */
    fun loadPeople() {
        if (shareProgress.value.isLoadingPeople) return
        shareProgress.update { it.copy(isLoadingPeople = true, peopleError = null) }
        viewModelScope.launch {
            try {
                val people = playlists.peopleWithAccess(playlistId)
                shareProgress.update { it.copy(isLoadingPeople = false, people = people) }
            } catch (ex: CancellationException) {
                throw ex
            } catch (ex: Exception) {
                val message = sharingFailureMessage(ex, TAG, "Couldn't load who has access to playlist $playlistId", "access.list", Message.PeopleLoadFailed)
                shareProgress.update { it.copy(isLoadingPeople = false, peopleError = message) }
            }
        }
    }

    /** Leaves the invite links as they are ([askToRemoveMember] asks first) */
    fun removeMember(uid: String) = removeMember(uid, InviteLinksChoice.Keep)

    /** Asks before removing the person with [uid], checking for invite links that still work */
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

    /** Doesn't remove the person [askToRemoveMember] asked about */
    fun onRemoveMemberDismissed() {
        shareProgress.update { it.copy(confirmingRemoval = null) }
    }

    /** Removes the person [askToRemoveMember] asked about, doing [links] with the invite links that still work */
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

    /** Removes [entry] from the playlist */
    fun entryRemoved(entry: PlaylistEntry) {
        playlists.edit { removeEntry(entry) }
    }

    /** Deletes the playlist and its entries */
    fun playlistDeleted() {
        playlists.edit { deletePlaylist(playlistId) }
    }

    /** Saves the playlist's new description */
    fun descriptionChanged(newDescription: String) {
        playlists.edit { setDescription(playlistId, newDescription) }
        UsageMetrics.playlistDescriptionChanged(hasDescription = newDescription.isNotBlank())
    }

    /** Saves the playlist's new title */
    fun titleChanged(newTitle: String) {
        playlists.edit { setTitle(playlistId, newTitle) }
    }

    /** Picks the song in playlist entry [entryId], or unpicks it if it's picked */
    fun toggleSongSelected(entryId: Int) = selection.toggle(entryId)

    /** Unpicks every song, keeping the chosen playlist */
    fun clearSongSelection() = selection.clear()

    /** Chooses the playlist to add the picked songs to */
    fun chooseSelectionTargetPlaylist(playlist: Playlist) = selection.chooseTarget(playlist)

    /** Creates a playlist and chooses it as the one to add the picked songs to */
    fun createSelectionTargetPlaylist(title: String, description: String) = selection.createTarget(title, description)

    /** Adds the picked songs to the playlist chosen for them, in this playlist's order */
    fun addSelectedSongsToPlaylist() {
        val state = state.value
        val target = selection.targetIn(state.selection) ?: return
        selection.addTo(target, state.songs) { userMessage.value = it }
    }

    /** Adds the picked songs that aren't in Favorites yet to it */
    fun addSelectedSongsToFavorites() = selection.addToFavorites(state.value.songs) { userMessage.value = it }

    /** Removes the picked songs from this playlist */
    fun removeSelectedSongs() = selection.removeFrom(state.value.songs)

    /** Called once the screen has shown the user message, so it isn't shown again */
    fun onUserMessageShown() {
        userMessage.value = null
    }

    /** Sends the user's feedback, with the screenshot if they kept it; does nothing if [message] is blank */
    fun sendFeedback(message: String, email: String?, screenshot: Screenshot?) {
        if (message.isBlank()) return
        val tags = UserFeedback.tags(signedIn = account.signedInUid.value != null, pro = account.isPlus.value)
        viewModelScope.launch {
            val sent = withContext(ioDispatcher) { feedback.send(UserFeedback(message, email, tags), screenshot) }
            userMessage.value = UserMessage(if (sent) Message.FeedbackSent else Message.FeedbackFailed)
        }
    }
}
