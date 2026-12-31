package com.gbros.tabslite.ui.playlist

import com.gbros.tabslite.ui.common.UserMessage
import com.gbros.tabslite.ui.common.Message
import com.gbros.tabslite.utilities.AppLog
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.gbros.tabslite.data.AccountRepository
import com.gbros.tabslite.data.PlaylistRepository
import com.gbros.tabslite.data.filter.FilterValue
import com.gbros.tabslite.data.filter.SearchText
import com.gbros.tabslite.data.history.PlayHistoryRepository
import com.gbros.tabslite.data.playlist.PlaylistEntry
import com.gbros.tabslite.data.playlist.PlaylistTab
import com.gbros.tabslite.data.sync.SharedPlaylist
import com.gbros.tabslite.data.tab.Tab
import com.gbros.tabslite.data.tag.TagRepository
import com.gbros.tabslite.ui.common.SongListArrangement
import com.gbros.tabslite.ui.common.SongListUiState
import com.gbros.tabslite.ui.common.SortBy
import com.gbros.tabslite.utilities.ErrorReports
import com.gbros.tabslite.utilities.TAG
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.IO
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.launch
import kotlin.time.Clock

/** Where downloading the tabs of a shared playlist stands, which its lyrics, votes, kinds, difficulties, capos and tunings come from */
enum class SongDetails {
    /** Some tabs aren't downloaded, and nothing the user did needs them yet */
    NotDownloaded,

    /** They're being downloaded, or will be once the owner's private tabs are joined */
    Downloading,

    /** Every tab the user can open is downloaded */
    Downloaded,

    /** The download failed, for example while offline; some may be downloaded */
    Failed,
}

/** What the shared playlist screen shows */
data class SharedPlaylistUiState(
    /** Whether the playlist is loading, loaded or couldn't be loaded */
    val status: Status = Status.Loading,
    /** The playlist's songs, sorted, and filtered while the filter is open; an entry's ID is its place in the playlist, from 1 */
    val list: SongListUiState = SongListUiState(sortBy = SortBy.PlaylistOrder),
    /** Whether the songs' tabs are downloaded. Until they are, [list]'s filter has no groups that need them. */
    val songDetails: SongDetails = SongDetails.NotDownloaded,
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

    /** Whether to offer the filters that need the songs' tabs downloaded ([SharedPlaylistViewModel.downloadDetails]) */
    val hasMoreFilters: Boolean get() = songDetails != SongDetails.Downloaded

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

/**
 * A playlist someone shared; for a member, loading it joins the owner's private tabs in it. Its tabs are only downloaded once
 * the user sorts or filters by something in them, since each is a billed read.
 */
class SharedPlaylistViewModel(
    /** The ID the playlist is shared under */
    private val shareId: String,
    /** Loads the shared playlist, joins its tabs and saves copies of it */
    private val playlists: PlaylistRepository,
    /** The user's tags for songs, to filter by */
    tags: TagRepository,
    /** When and how often songs were played, to sort by */
    playHistory: PlayHistoryRepository,
    /** Says whether this edition has accounts */
    private val account: AccountRepository,
    /** Where songs are filtered, which blocks */
    ioDispatcher: CoroutineDispatcher = Dispatchers.IO,
    /** The time */
    clock: Clock = Clock.System,
) : ViewModel(), SharedPlaylistListActions {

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

    /** The playlist's stored tabs, by ID */
    private val storedTabs = MutableStateFlow<Map<String, Tab>>(emptyMap())

    /** Whether the playlist's tabs are downloaded */
    private val songDetails = MutableStateFlow(SongDetails.NotDownloaded)

    /** Asks for the playlist's tabs to be downloaded, which waits until it's loaded and its private tabs are joined */
    private val downloads = Channel<Unit>(Channel.CONFLATED)

    /** The order the songs are shown in, which starts as the playlist's own each time it's opened */
    private val sortBy = MutableStateFlow(SortBy.PlaylistOrder)

    /** The playlist's songs, sorted, and filtered while the filter is open */
    private val songList = SongListArrangement(
        combine(status, storedTabs) { status, tabs -> (status as? SharedPlaylistUiState.Status.Loaded)?.songs(tabs).orEmpty() },
        playlistId = null, page = "shared_playlist", playlists, tags, playHistory, chosenSort = sortBy, sortOptions = SortBy::forPlaylist, ioDispatcher, clock,
    )

    init {
        viewModelScope.launch {
            reloads.collectLatest {
                status.value = SharedPlaylistUiState.Status.Loading
                songDetails.value = SongDetails.NotDownloaded
                val loaded = load()
                status.value = loaded
                if (loaded !is SharedPlaylistUiState.Status.Loaded) return@collectLatest
                var openable = loaded
                if (loaded.playlist.isMember) {
                    status.value = loaded.copy(isJoiningTabs = true)
                    openable = loaded.copy(lockedTabIds = joinTabs(loaded.playlist))
                    storedTabs.value = storedTabsOf(loaded.playlist)
                    status.value = openable
                }
                if (openable.missingTabIds().isEmpty()) songDetails.value = SongDetails.Downloaded
                updateDetails()  // the user may have sorted or filtered before a reload
                for (request in downloads) download(openable)
            }
        }
    }

    /** What the shared playlist screen shows */
    val state: StateFlow<SharedPlaylistUiState> = combine(
        status, combine(songList.state, songDetails, ::Pair), isSaving, savedCopy, userMessage,
    ) { status, (list, details), isSaving, savedCopy, message ->
        // with only some tabs downloaded, these would leave out songs that match
        val filter = list.filter?.let { filter -> if (details == SongDetails.Downloaded) filter else filter.copy(options = filter.options.filterKeys { !it.isTabDetail }) }
        SharedPlaylistUiState(status, list.copy(filter = filter), details, isSaving, account.accountsAvailable, account.proAvailable, savedCopy, message)
    }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), SharedPlaylistUiState(accountsAvailable = account.accountsAvailable, proAvailable = account.proAvailable))

    /** Loads the playlist again */
    fun retry() {
        reloads.value++
    }

    /** Shows the songs in [sortBy]'s order while this screen is open, downloading their tabs if that needs them */
    override fun sort(sortBy: SortBy) {
        songList.useLatestPlays()
        this.sortBy.value = sortBy
        updateDetails(retries = true)
    }

    /** The screen came to the front, which may sort the songs by later plays ([SongListArrangement.onShown]) */
    fun onShown() = songList.onShown()

    /** Opens the filter, with nothing picked or typed */
    override fun openFilter() = songList.openFilter()

    /** Closes the filter, which shows every song again */
    override fun closeFilter() {
        songList.closeFilter()
        // nothing needs what couldn't be downloaded any more
        if (!needsDetails()) songDetails.compareAndSet(SongDetails.Failed, SongDetails.NotDownloaded)
    }

    /** Shows only the songs that match [text] and the picked values, downloading their tabs if [text] needs them */
    override fun setFilterText(text: String) {
        songList.setFilterText(text)
        updateDetails()
    }

    /** Picks [value] to filter the songs by, or unpicks it */
    override fun toggleFilter(value: FilterValue) = songList.toggleFilter(value)

    /** Unpicks every value and empties the text, leaving the filter open */
    override fun clearFilter() = songList.clearFilter()

    /** Downloads the songs' tabs, for the filters that need them or after it failed; does nothing if they're downloaded or that's under way */
    override fun downloadDetails() {
        if (songDetails.value == SongDetails.Downloading || songDetails.value == SongDetails.Downloaded) return
        songDetails.value = SongDetails.Downloading
        downloads.trySend(Unit)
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
        playlists.loadShared(shareId)?.let { playlist ->
            storedTabs.value = storedTabsOf(playlist)
            SharedPlaylistUiState.Status.Loaded(playlist)
        } ?: SharedPlaylistUiState.Status.NotFound
    } catch (ex: CancellationException) {
        throw ex
    } catch (ex: Exception) {
        AppLog.w(TAG, "Couldn't load shared playlist $shareId", ex)
        SharedPlaylistUiState.Status.Error
    }

    /** The playlist's stored tabs by ID; empty if they can't be read, as the playlist shows without them */
    private suspend fun storedTabsOf(playlist: SharedPlaylist.Snapshot): Map<String, Tab> = try {
        playlists.storedTabsOf(playlist)
    } catch (ex: CancellationException) {
        throw ex
    } catch (ex: Exception) {
        ErrorReports.unexpected(TAG, "Couldn't read the stored tabs of shared playlist $shareId", ex, "playlist.details")
        emptyMap()
    }

    /** Downloads the tabs of [loaded] that aren't stored; ones the server doesn't return are left without details */
    private suspend fun download(loaded: SharedPlaylistUiState.Status.Loaded) {
        songDetails.value = SongDetails.Downloading
        val result = try {
            playlists.downloadTabs(loaded.missingTabIds())
            SongDetails.Downloaded
        } catch (ex: CancellationException) {
            throw ex
        } catch (ex: Exception) {
            ErrorReports.unexpected(TAG, "Couldn't download the tabs of shared playlist $shareId", ex, "playlist.details")
            SongDetails.Failed
        }
        storedTabs.value = storedTabsOf(loaded.playlist)
        songDetails.value = result
    }

    /** Downloads the tabs if the sort or typed text needs them; after a failure only if [retries], so typing doesn't try on each letter */
    private fun updateDetails(retries: Boolean = false) {
        if (needsDetails() && (retries || songDetails.value != SongDetails.Failed)) downloadDetails()
    }

    /** Whether the songs are sorted or filtered by something that isn't in the shared playlist itself */
    private fun needsDetails(): Boolean {
        val text = SearchText.parse(songList.filterText)
        if (sortBy.value == SortBy.Popularity || text.searchesLyrics) return true
        val readsNames = !text.isEmpty || sortBy.value == SortBy.Name || sortBy.value == SortBy.ArtistName
        val loaded = status.value as? SharedPlaylistUiState.Status.Loaded ?: return false
        return readsNames && loaded.songs(storedTabs.value).any { it.tab.songName.isBlank() && it.tab.tabId !in loaded.lockedTabIds }
    }

    /** The tabs the user can open that aren't stored with everything songs are sorted and filtered by */
    private fun SharedPlaylistUiState.Status.Loaded.missingTabIds(): Set<String> = playlist.entries.mapTo(LinkedHashSet()) { it.tabId }.filterTo(LinkedHashSet()) { tabId ->
        val stored = storedTabs.value[tabId]
        tabId !in lockedTabIds && (stored == null || stored.content.isBlank() || stored.hasUnknownDetails)
    }

    /** The playlist's songs, with their details from [tabs] and otherwise unknown ones, which match no filter */
    private fun SharedPlaylistUiState.Status.Loaded.songs(tabs: Map<String, Tab>): List<PlaylistTab> = playlist.entries.mapIndexed { index, entry ->
        val tab = tabs[entry.tabId] ?: Tab(entry.tabId, difficulty = "", tuning = "")
        PlaylistTab(
            tab.copy(songName = entry.songName.ifBlank { tab.songName }, artistName = entry.artistName.ifBlank { tab.artistName }),
            // numbered, as a tab can be in the playlist twice
            PlaylistEntry(entryId = index + 1, NOT_STORED, entry.tabId, nextEntryId = null, prevEntryId = null, entry.dateAdded, entry.transpose),
        )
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

    private companion object {
        /** The playlist ID of the songs' entries, which aren't in any of the user's playlists */
        const val NOT_STORED = Int.MIN_VALUE
    }
}
