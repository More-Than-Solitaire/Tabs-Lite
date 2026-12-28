package com.gbros.tabslite.ui.playlist

import com.gbros.tabslite.utilities.AppLog
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.gbros.tabslite.ui.common.InviteLinksChoice
import com.gbros.tabslite.ui.common.Message
import com.gbros.tabslite.ui.common.PeopleSharing
import com.gbros.tabslite.ui.common.RemovePersonUiState
import com.gbros.tabslite.data.AccountRepository
import com.gbros.tabslite.data.PlaylistExportFormat
import com.gbros.tabslite.data.PlaylistExportState
import com.gbros.tabslite.data.PlaylistExporter
import com.gbros.tabslite.data.PlaylistRepository
import com.gbros.tabslite.data.tag.TagRepository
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
import com.gbros.tabslite.ui.common.launchFeedback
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
    /** The names of the user's tags on each song, by its tab's ID */
    val tagNames: Map<String, List<String>> = emptyMap(),
    /** The tabs moderators answered about that the user hasn't seen the answer to, which the list marks */
    val newResponseTabIds: Set<String> = emptySet(),
    /** Where exporting a playlist stands; there's one export at a time, so it may be of another playlist */
    val songExport: PlaylistExportState = PlaylistExportState(),
    /** A message to show the user, or null; cleared once shown */
    val userMessage: UserMessage? = null,
) {
    /** Whether the playlist has songs to export */
    val canExport: Boolean get() = songs.isNotEmpty()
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
    /** The user's tags for songs */
    tags: TagRepository,
    /** The signed in account, for its Pro status and email */
    private val account: AccountRepository,
    /** Sends the feedback the user writes in the menu */
    private val feedback: FeedbackSender,
    /** What moderators answered about the user's tabs and fixes */
    reviews: ReviewResponseRepository,
    /** Exports the playlist */
    private val exporter: PlaylistExporter,
    /** Where feedback is sent, which blocks */
    private val ioDispatcher: CoroutineDispatcher = Dispatchers.IO,
) : ViewModel() {

    /** Sharing the playlist with a link: the work in progress and its result, which [state] shows */
    private data class ShareProgress(
        /** Whether the playlist is being shared or unshared */
        val isUpdating: Boolean = false,
        /** The last sharing error to show, or null */
        val error: Message? = null,
    )

    /** The link sharing in progress and its result */
    private val shareProgress = MutableStateFlow(ShareProgress())

    /** Inviting people to the playlist, listing them and removing them */
    private val people = PeopleSharing(viewModelScope, account, showMessage = { userMessage.value = it }, target = { PlaylistTarget() })

    /** The songs picked from the playlist, which can be added to any other one */
    private val selection = SongSelection(playlists, tags, viewModelScope, excludedPlaylistId = playlistId)
        .also { it.unpickRemovedFrom(playlists.observePlaylistTabs(playlistId)) }

    /** A message to show the user, or null once shown */
    private val userMessage = MutableStateFlow<UserMessage?>(null)

    /** The playlist and sharing, before the selection, message and email are added */
    private val playlistState = combine(
        playlists.observePlaylist(playlistId),
        playlists.observePlaylistTabs(playlistId),
        account.isPlus,
        combine(playlists.observeShareLink(playlistId), playlists.observeMembers(playlistId)) { link, members -> link to members },
        combine(shareProgress, people.progress, ::Pair),
    ) { playlist, songs, isPlus, (shareLink, members), (share, people) ->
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
            inviteLink = people.inviteLink,
            isCreatingInvite = people.isCreatingInvite,
            linkToSend = people.linkToSend,
            people = people.people,
            isLoadingPeople = people.isLoadingPeople,
            peopleError = people.peopleError,
            removingMembers = people.removing,
            confirmingRemoval = people.confirmingRemoval?.copy(canMakeNewLink = isPlus),
        )
    }

    /** What the playlist screen shows */
    val state: StateFlow<PlaylistUiState> = combine(
        playlistState,
        combine(selection.picks, playlists.observeFavoriteTabIds(), tags.namesByTab, ::Triple),
        combine(userMessage, exporter.state, ::Pair),
        account.currentUser,
        reviews.unreadTabIds,
    ) { playlist, (picks, favoriteTabIds, tagNames), (message, export), user, newResponses ->
        val selection = picks.uiState(playlist.songs, removable = playlist.songs, favoriteTabIds)
        playlist.copy(newResponseTabIds = newResponses, tagNames = tagNames, selection = selection, songExport = export, userMessage = message, accountEmail = user?.email)
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), PlaylistUiState(isLoading = true, accountsAvailable = account.accountsAvailable, proAvailable = account.proAvailable))

    /** Shares the playlist with a link, or gets its link if it's already shared; the link is then in [PlaylistUiState.linkToSend] */
    fun share() = updateShare(Message.PlaylistShareFailed) {
        val link = playlists.share(playlistId)
        people.send(link)
        account.onProFeatureUsed()
    }

    /** The screen sent [PlaylistUiState.linkToSend], so it isn't sent again */
    fun onLinkSent() = people.onLinkSent()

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
    fun invite() = people.invite()

    /** Loads who the playlist is shared with into [PlaylistUiState.people] */
    fun loadPeople() = people.loadPeople()

    /** Asks before removing the person with [uid], checking for invite links that still work */
    fun askToRemoveMember(uid: String) = people.askToRemove(uid)

    /** Doesn't remove the person [askToRemoveMember] asked about */
    fun onRemoveMemberDismissed() = people.onRemoveDismissed()

    /** Removes the person [askToRemoveMember] asked about, doing [links] with the invite links that still work */
    fun onRemoveMemberConfirmed(links: InviteLinksChoice) = people.onRemoveConfirmed(links)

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

    /** Exports the playlist to [destination]: a file for the song list, and otherwise a folder to make the tabs' folder in */
    fun export(format: PlaylistExportFormat, destination: String) = exporter.start(playlistId, format, destination)

    /** Ends the export after the song it's on, keeping the files written */
    fun cancelExport() = exporter.cancel()

    /** The user closed the export's result */
    fun onExportClosed() = exporter.onClosed()

    /** Picks the song in playlist entry [entryId], or unpicks it if it's picked */
    fun toggleSongSelected(entryId: Int) = selection.toggle(entryId)

    /** Picks the songs in playlist entries [entryIds], beside those already picked */
    fun selectSongs(entryIds: Collection<Int>) = selection.select(entryIds)

    /** Unpicks every song */
    fun clearSongSelection() = selection.clear()

    /** Creates a playlist from the picked songs' checklist, which then shows in it */
    fun createPlaylistForSelectedSongs(title: String, description: String) = selection.createPlaylist(title, description)

    /** Adds the picked songs to the playlists [add], in this playlist's order, and removes them from [remove] */
    fun changeSelectedSongsPlaylists(add: List<Playlist>, remove: List<Playlist>) =
        selection.changePlaylists(add, remove, state.value.songs) { userMessage.value = it }

    /** Adds tags to the picked songs and removes others from them */
    fun changeSelectedSongsTags(change: TagRepository.Change) = selection.changeTags(change, state.value.songs) { userMessage.value = it }

    /** Adds the picked songs that aren't in Favorites yet to it */
    fun addSelectedSongsToFavorites() = selection.addToFavorites(state.value.songs) { userMessage.value = it }

    /** Removes the picked songs from this playlist */
    fun removeSelectedSongs() = selection.removeFrom(state.value.songs)

    /** Called once the screen has shown the user message, so it isn't shown again */
    fun onUserMessageShown() {
        userMessage.value = null
    }

    /** Sends the user's feedback, with the screenshot if they kept it; does nothing if [message] is blank */
    fun sendFeedback(message: String, email: String?, screenshot: Screenshot?) =
        viewModelScope.launchFeedback(feedback, account, ioDispatcher, message, email, screenshot) { userMessage.value = it }

    /** The playlist, for [people] to share */
    private inner class PlaylistTarget : PeopleSharing.Target {
        override val logName = "playlist $playlistId"
        override val inviteReport = "playlist.invite"

        override suspend fun invite() = playlists.invite(playlistId)

        override suspend fun peopleWithAccess() = playlists.peopleWithAccess(playlistId)

        override suspend fun hasLiveInvites() = playlists.hasLiveInvites(playlistId)

        override suspend fun cancelInviteLinks() = playlists.cancelInviteLinks(playlistId)

        override suspend fun remove(uid: String) = playlists.removeMember(playlistId, uid)
    }
}
