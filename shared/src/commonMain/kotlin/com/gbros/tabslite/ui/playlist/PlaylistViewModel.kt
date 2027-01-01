package com.gbros.tabslite.ui.playlist

import com.gbros.tabslite.ui.common.SongSelectionActions
import com.gbros.tabslite.data.filter.FilterValue
import com.gbros.tabslite.data.history.PlayHistoryRepository
import com.gbros.tabslite.ui.common.SongListArrangement
import com.gbros.tabslite.ui.common.SongListUiState
import com.gbros.tabslite.ui.common.SortBy
import kotlin.time.Clock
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
import com.gbros.tabslite.data.ProFeature
import com.gbros.tabslite.data.tag.SongTag
import com.gbros.tabslite.data.tag.TagRepository
import com.gbros.tabslite.data.ReviewResponseRepository
import com.gbros.tabslite.data.playlist.Playlist
import com.gbros.tabslite.data.playlist.PlaylistEntry
import com.gbros.tabslite.data.playlist.PlaylistTab
import com.gbros.tabslite.data.sync.SharingException
import com.gbros.tabslite.data.sync.SharingProblem
import com.gbros.tabslite.data.sync.WriteQueuedException
import com.gbros.tabslite.data.sync.SharingRules
import com.gbros.tabslite.ui.common.sharingFailureMessage
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.IO
import com.gbros.tabslite.utilities.FeedbackSender
import com.gbros.tabslite.utilities.Screenshot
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
import kotlinx.coroutines.flow.getAndUpdate
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

/** What the playlist screen shows */
data class PlaylistUiState(
    /** The playlist's title; empty until read */
    val title: String = "",
    /** The playlist's description; empty until read or if it has none */
    val description: String = "",
    /** The playlist's songs as they're shown: in the playlist's own order until the user sorts or filters them */
    val list: SongListUiState = SongListUiState(sortBy = SortBy.PlaylistOrder),

    /** Whether the signed in account has Tabs Lite Pro now, which sharing needs */
    val isPlus: Boolean = false,
    /** Whether it's still unknown if the account has Pro, so [isPlus] being false means nothing yet */
    val isCheckingPro: Boolean = false,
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
    /** The IDs of the tabs in Favorites, for the menu on a song that adds it there (iOS) */
    val favoriteTabIds: Set<String> = emptySet(),
    /** The user's tags on each song, by its tab's ID */
    val tagsOfTabs: Map<String, List<SongTag>> = emptyMap(),
    /** The tabs moderators answered about that the user hasn't seen the answer to, which the list marks */
    val newResponseTabIds: Set<String> = emptySet(),
    /** Where exporting a playlist stands; there's one export at a time, so it may be of another playlist */
    val songExport: PlaylistExportState = PlaylistExportState(),
    /** A message to show the user, or null; cleared once shown */
    val userMessage: UserMessage? = null,
) {
    /** The songs that are shown */
    val songs: List<PlaylistTab> get() = list.songs
    /** The playlist hasn't been read yet, so the screen shows nothing rather than an empty playlist */
    val isLoading: Boolean get() = list.isLoading
    /** Whether songs can be moved, which only makes sense while all of them are shown in the playlist's own order */
    val canReorder: Boolean get() = list.sortBy == SortBy.PlaylistOrder && list.filter?.isFiltering != true
    /** Whether the playlist has songs to export */
    val canExport: Boolean get() = list.allSongs.isNotEmpty()
    /** Whether the playlist has a Share button; sharing is a Pro feature, so an edition without Pro has none */
    val canShare: Boolean get() = proAvailable
    /** Whether Send feedback is an email (without accounts) rather than the feedback form */
    val sendsFeedbackByEmail: Boolean get() = !accountsAvailable
    /** Whether the playlist has been read and has no songs */
    val isEmpty: Boolean get() = list.isEmpty
}

/** One of the user's playlists: its songs, title and description, and sharing it */
class PlaylistViewModel(
    /** The playlist shown */
    private val playlistId: Int,
    /** The playlist, its songs and sharing it */
    private val playlists: PlaylistRepository,
    /** The user's tags for songs */
    tags: TagRepository,
    /** When and how often songs were played, to sort by */
    playHistory: PlayHistoryRepository,
    /** The signed in account, for its Pro status and email */
    private val account: AccountRepository,
    /** Sends the feedback the user writes in the menu */
    private val feedback: FeedbackSender,
    /** What moderators answered about the user's tabs and fixes */
    reviews: ReviewResponseRepository,
    /** Exports the playlist */
    private val exporter: PlaylistExporter,
    /** Where feedback is sent and songs are filtered, which block */
    private val ioDispatcher: CoroutineDispatcher = Dispatchers.IO,
    /** The time */
    clock: Clock = Clock.System,
) : ViewModel(), PlaylistActions, PlaylistSharingActions, SongSelectionActions {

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

    /** The order the songs are shown in, which starts as the playlist's own each time it's opened */
    private val sortBy = MutableStateFlow(SortBy.PlaylistOrder)

    /** The playlist's songs, sorted, and filtered while the filter is open */
    private val songList = SongListArrangement(
        playlists.observePlaylistTabs(playlistId), playlistId, page = "playlist", playlists, tags, playHistory,
        chosenSort = sortBy, sortOptions = SortBy::forPlaylist, ioDispatcher, clock,
    )

    /** The playlist and sharing, before the selection, message and email are added */
    private val playlistState = combine(
        playlists.observePlaylist(playlistId),
        songList.state,
        combine(account.isPlus, account.isCheckingPro, ::Pair),
        combine(playlists.observeShareLink(playlistId), playlists.observeMembers(playlistId)) { link, members -> link to members },
        combine(shareProgress, people.progress, ::Pair),
    ) { playlist, list, (isPlus, isCheckingPro), (shareLink, members), (share, people) ->
        PlaylistUiState(
            title = playlist?.title.orEmpty(),
            description = playlist?.description.orEmpty(),
            list = list,
            isPlus = isPlus,
            isCheckingPro = isCheckingPro,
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
        combine(selection.picks, playlists.observeFavoriteTabIds(), tags.tagsOfTabs, ::Triple),
        combine(userMessage, exporter.state, ::Pair),
        account.currentUser,
        reviews.unreadTabIds,
    ) { playlist, (picks, favoriteTabIds, tagsOfTabs), (message, export), user, newResponses ->
        val selection = picks.uiState(playlist.list.allSongs, removable = playlist.list.allSongs, favoriteTabIds)
        playlist.copy(newResponseTabIds = newResponses, favoriteTabIds = favoriteTabIds, tagsOfTabs = tagsOfTabs, selection = selection, songExport = export, userMessage = message, accountEmail = user?.email)
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), PlaylistUiState(list = SongListUiState(sortBy = SortBy.PlaylistOrder, isLoading = true), isCheckingPro = true, accountsAvailable = account.accountsAvailable, proAvailable = account.proAvailable))

    /** Shares the playlist with a link, or gets its link if it's already shared; the link is then in [PlaylistUiState.linkToSend] */
    override fun share() = updateShare(Message.PlaylistShareFailed) {
        val link = playlists.share(playlistId)
        people.send(link)
        account.onProFeatureUsed(ProFeature.SharePlaylist)
    }

    /** The screen sent [PlaylistUiState.linkToSend], so it isn't sent again */
    fun onLinkSent() = people.onLinkSent()

    /** Stops sharing the playlist with a link */
    override fun stopSharing() = updateShare(Message.PlaylistUnshareFailed) {
        playlists.stopSharing(playlistId)
    }

    /** Clears [PlaylistUiState.shareError] */
    override fun dismissShareError() {
        shareProgress.update { it.copy(error = null) }
    }

    /** Runs [action] unless a share or unshare is already running, showing what went wrong if it fails ([failed] if it's unexpected) */
    private fun updateShare(failed: Message, action: suspend () -> Unit) {
        if (shareProgress.value.isUpdating) return
        shareProgress.update { it.copy(isUpdating = true, error = null) }
        viewModelScope.launch {
            try {
                action()
            } catch (ex: CancellationException) {
                throw ex
            } catch (ex: Exception) {
                val message = sharingFailureMessage(ex, TAG, "Couldn't change how playlist $playlistId is shared", "playlist.share", failed, withLink = true)
                when {
                    // the share sheet already shows the change, which is made once back online
                    ex is WriteQueuedException -> userMessage.value = UserMessage(message)
                    ex is SharingException && ex.problem in PROBLEMS_WITH_THE_PLAYLIST -> userMessage.value = UserMessage(message, isError = true)
                    else -> shareProgress.update { it.copy(error = message) }
                }
            } finally {
                shareProgress.update { it.copy(isUpdating = false) }
            }
        }
    }

    /** Each tap makes another, so a link can be sent to one person at a time. */
    override fun invite() = people.invite()

    override fun onProNeeded() = people.onProNeeded()

    /** Loads who the playlist is shared with into [PlaylistUiState.people] */
    override fun loadPeople() = people.loadPeople()

    /** Asks before removing the person with [uid], checking for invite links that still work */
    override fun askToRemoveMember(uid: String) = people.askToRemove(uid)

    /** Doesn't remove the person [askToRemoveMember] asked about */
    override fun onRemoveMemberDismissed() = people.onRemoveDismissed()

    /** Removes the person [askToRemoveMember] asked about, doing [links] with the invite links that still work */
    override fun onRemoveMemberConfirmed(links: InviteLinksChoice) = people.onRemoveConfirmed(links)

    /** Shows the songs in [sortBy]'s order while this screen is open, leaving the playlist's own order as it is */
    override fun sort(sortBy: SortBy) {
        songList.useLatestPlays()
        this.sortBy.value = sortBy
    }

    /** The screen came to the front, which may sort the songs by later plays ([SongListArrangement.onShown]) */
    fun onShown() = songList.onShown()

    /** Opens the filter, with nothing picked or typed */
    override fun openFilter() = songList.openFilter()

    /** Closes the filter, which shows every song again */
    override fun closeFilter() = songList.closeFilter()

    /** Shows only the songs that match [text] and the picked values */
    override fun setFilterText(text: String) = songList.setFilterText(text)

    /** Picks [value] to filter the songs by, or unpicks it */
    override fun toggleFilter(value: FilterValue) = songList.toggleFilter(value)

    /** Unpicks every value and empties the text, leaving the filter open */
    override fun clearFilter() = songList.clearFilter()

    /** By entry IDs, so it's right even before the state shows an earlier move. */
    override fun moveEntry(entryId: Int, targetEntryId: Int, after: Boolean) {
        AppLog.d(TAG, "Moving entry $entryId to ${if (after) "after" else "before"} entry $targetEntryId")
        playlists.edit { moveEntry(entryId, targetEntryId, after) }
    }

    /** Removes [entry] from the playlist */
    override fun entryRemoved(entry: PlaylistEntry) {
        playlists.edit { removeEntry(entry) }
    }

    /** The song [removeSong] removed last, for its message's Undo; null once it's back */
    private val removedSong = MutableStateFlow<PlaylistEntry?>(null)

    /** Removes [entry] from the playlist without having asked, so a message offers to undo it */
    fun removeSong(entry: PlaylistEntry) {
        val title = state.value.title
        playlists.edit {
            removedSong.value = removeEntry(entry) ?: return@edit
            userMessage.value = UserMessage(Message.SongsRemovedFromPlaylist, listOf(title), action = UserMessage.Action.UndoDelete)
        }
    }

    /** Does what the message's button says */
    fun onUserMessageAction(action: UserMessage.Action) {
        if (action != UserMessage.Action.UndoDelete) return
        val removed = removedSong.getAndUpdate { null } ?: return
        playlists.edit { restoreEntry(removed) }
    }

    /** Deletes the playlist and its entries */
    override fun playlistDeleted() {
        playlists.edit { deletePlaylist(playlistId) }
    }

    /** Saves the playlist's new description */
    override fun descriptionChanged(newDescription: String) {
        playlists.edit { setDescription(playlistId, newDescription) }
        UsageMetrics.playlistDescriptionChanged(hasDescription = newDescription.isNotBlank())
    }

    /** Saves the playlist's new title */
    override fun titleChanged(newTitle: String) {
        playlists.edit { setTitle(playlistId, newTitle) }
    }

    /** Exports the playlist to [destination]: a file for the song list, and otherwise a folder to make the tabs' folder in */
    override fun export(format: PlaylistExportFormat, destination: String) = exporter.start(playlistId, format, destination)

    /** Ends the export after the song it's on, keeping the files written */
    override fun cancelExport() = exporter.cancel()

    /** The user closed the export's result */
    override fun onExportClosed() = exporter.onClosed()

    /** Picks the song in playlist entry [entryId], or unpicks it if it's picked */
    override fun toggleSongSelected(entryId: Int) = selection.toggle(entryId)

    /** Picks the songs in playlist entries [entryIds], beside those already picked */
    override fun selectSongs(entryIds: Collection<Int>) = selection.select(entryIds)

    /** Unpicks every song */
    override fun clearSongSelection() = selection.clear()

    /** Creates a playlist from the picked songs' checklist, which then shows in it */
    override fun createPlaylistForSelectedSongs(title: String, description: String) = selection.createPlaylist(title, description)

    /** Adds the picked songs to the playlists [add], in the order they are shown in, and removes them from [remove] */
    override fun changeSelectedSongsPlaylists(add: List<Playlist>, remove: List<Playlist>) =
        selection.changePlaylists(add, remove, state.value.list.allSongs) { userMessage.value = it }

    /** Adds tags to the picked songs and removes others from them */
    override fun changeSelectedSongsTags(change: TagRepository.Change) = selection.changeTags(change, state.value.list.allSongs) { userMessage.value = it }

    /** Adds the picked songs that aren't in Favorites yet to it */
    override fun addSelectedSongsToFavorites() = selection.addToFavorites(state.value.list.allSongs) { userMessage.value = it }

    /** Removes the picked songs from this playlist */
    override fun removeSelectedSongs() = selection.removeFrom(state.value.list.allSongs)

    /** Called once the screen has shown the user message, so it isn't shown again */
    override fun onUserMessageShown() {
        userMessage.value = null
    }

    /** Sends the user's feedback, with the screenshot if they kept it; does nothing if [message] is blank */
    override fun sendFeedback(message: String, email: String?, screenshot: Screenshot?) =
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

/** What keeps a playlist from being shared with a link that the user can change on its screen, so they're told there rather than in the share sheet */
private val PROBLEMS_WITH_THE_PLAYLIST = setOf(SharingProblem.PrivateTabs, SharingProblem.SharedWithPeople)
