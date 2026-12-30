package com.gbros.tabslite.ui.home

import com.gbros.tabslite.LoadingState
import com.gbros.tabslite.ui.common.CreateOnWeb
import com.gbros.tabslite.ui.common.createUserPlaylist
import com.gbros.tabslite.utilities.Screenshot
import com.gbros.tabslite.utilities.AppLog
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.gbros.tabslite.ui.common.Message
import com.gbros.tabslite.data.tab.DraftSummary
import com.gbros.tabslite.data.tab.ReviewResponse
import com.gbros.tabslite.data.AccountRepository
import com.gbros.tabslite.data.FolderImportState
import com.gbros.tabslite.data.FolderImporter
import com.gbros.tabslite.data.FontStyle
import com.gbros.tabslite.data.PlaylistRepository
import com.gbros.tabslite.data.PagedSongs
import com.gbros.tabslite.data.ReviewResponseRepository
import com.gbros.tabslite.data.PlaylistRepository.ImportStatus
import com.gbros.tabslite.data.Settings
import com.gbros.tabslite.data.SettingsRepository
import com.gbros.tabslite.data.TabRepository
import com.gbros.tabslite.data.tag.SongTag
import com.gbros.tabslite.data.search.LocalSearch
import com.gbros.tabslite.data.search.SavedSearchDetails
import com.gbros.tabslite.data.search.SavedSearchRepository
import com.gbros.tabslite.data.tag.TagRepository
import com.gbros.tabslite.data.ThemeSelection
import com.gbros.tabslite.data.history.SongPlays
import com.gbros.tabslite.data.history.PlayHistoryRepository
import com.gbros.tabslite.data.playlist.Playlist
import com.gbros.tabslite.data.playlist.PlaylistBackup
import com.gbros.tabslite.data.playlist.PlaylistEntry
import com.gbros.tabslite.data.playlist.PlaylistTab
import com.gbros.tabslite.data.filter.FilterValue
import com.gbros.tabslite.data.filter.SongFilter
import com.gbros.tabslite.data.filter.filterSongs
import com.gbros.tabslite.ui.search.TabSearchBarViewModel
import com.gbros.tabslite.utilities.ErrorReports
import com.gbros.tabslite.utilities.DocumentFiles
import com.gbros.tabslite.utilities.FeedbackSender
import com.gbros.tabslite.utilities.TAG
import com.gbros.tabslite.utilities.TabsBackend
import com.gbros.tabslite.ui.common.PlaylistsSortBy
import com.gbros.tabslite.ui.common.SongSelection
import com.gbros.tabslite.ui.common.SongSelectionUiState
import com.gbros.tabslite.ui.common.SongFilterUiState
import com.gbros.tabslite.ui.common.SortBy
import com.gbros.tabslite.ui.common.UserMessage
import com.gbros.tabslite.ui.common.launchFeedback
import com.gbros.tabslite.utilities.UsageMetrics
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.IO
import kotlinx.coroutines.delay
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlin.time.Clock
import kotlin.time.Duration
import kotlin.time.Duration.Companion.hours
import kotlin.time.Instant

/** The songs that can still be fetched for the end of a list */
data class MoreSongsUiState(
    /** [LoadingState.Loading] while they're being fetched, [LoadingState.Error] if that failed, otherwise [LoadingState.NotStarted] */
    val loadingState: LoadingState = LoadingState.NotStarted,
    /**
     * Whether to fetch them as the user nears the end of the list. If not, there's a button for it: they don't go at the end, so the
     * user would stay there and fetch every page.
     */
    val loadsAtEnd: Boolean = true,
)

/** One of the song lists on the home screen (Favorites or Popular) */
data class SongListUiState(
    /** The songs, sorted by [sortBy] */
    val songs: List<PlaylistTab> = emptyList(),
    /** The order the songs are in */
    val sortBy: SortBy = SortBy.DateAdded,
    /** The orders the user can pick */
    val sortOptions: List<SortBy> = SortBy.FOR_POPULAR,
    /**
     * When each song was last played, by its tab's ID, in ms since the epoch, without the songs there's no record of; null unless
     * they're sorted by it. It's up to date, while the songs stay where they are for a while after they're played.
     */
    val lastPlayed: Map<String, Long>? = null,
    /** How many times each song was played, by its tab's ID, also 0; null unless they're sorted by it. It's up to date, as [lastPlayed] is. */
    val timesPlayed: Map<String, Int>? = null,
    /** What the user narrows [songs] down with, or null while they aren't */
    val filter: SongFilterUiState? = null,
    /** Every song in the list, whether or not it matches [filter] */
    val allSongs: List<PlaylistTab> = songs,
    /** What can still be fetched, which only Popular has, and has while [songs] is empty if it's the newly added ones; null if that's nothing */
    val more: MoreSongsUiState? = null,

    /** The list hasn't been read yet, so the screen shows nothing rather than an empty list */
    val isLoading: Boolean = false,
) {
    /** Whether the list has been read and has no songs */
    val isEmpty: Boolean get() = !isLoading && allSongs.isEmpty()
}

/** Something listed on the Playlists page */
sealed interface PlaylistsItem {
    /** One of the user's playlists */
    data class OfPlaylist(val playlist: Playlist) : PlaylistsItem

    /** A saved search */
    data class OfSearch(val details: SavedSearchDetails) : PlaylistsItem
}

/** What the home screen shows */
data class HomeUiState(
    /** The songs in Favorites */
    val favorites: SongListUiState = SongListUiState(sortBy = Settings().favoritesSort),
    /** The songs in the Popular list */
    val popular: SongListUiState = SongListUiState(sortBy = Settings().popularSort),

    /** Only the ones that match [playlistQuery] */
    val playlists: List<Playlist> = emptyList(),
    /** The order of [playlists] */
    val playlistsSortBy: PlaylistsSortBy = Settings().playlistSort,
    /** What the user is searching their playlists for; [playlists] only has the ones that match it */
    val playlistQuery: String = "",

    /** The user's [playlists] and saved searches together, in the order they're listed; only the ones that match [playlistQuery] */
    val playlistItems: List<PlaylistsItem> = emptyList(),
    /** How many saved searches there are, whatever [playlistQuery] is */
    val savedSearchCount: Int = 0,

    /** Whatever [playlistQuery] is */
    val playlistCount: Int = 0,
    /** The sync IDs of the playlists the signed in account shares with a link; empty when signed out */
    val sharedPlaylistSyncIds: Set<String> = emptySet(),
    /** The sync IDs of the signed in account's playlists that are shared with people */
    val playlistsSharedWithPeople: Set<String> = emptySet(),

    /** The iOS app applies it from its home state */
    val appTheme: ThemeSelection = Settings().appTheme,
    /** The font tab content is shown in */
    val fontStyle: FontStyle = Settings().fontStyle,
    /** Whether Import tab first says which files it reads; false once the user asked not to be told again */
    val showImportTabFormats: Boolean = !Settings().importTabFormatsDismissed,
    /** Whether the signed in account has Tabs Lite Pro now */
    val isPlus: Boolean = false,
    /** The signed in account's email address, which the feedback form starts with, or null if signed out */
    val accountEmail: String? = null,
    /** Whether this edition has accounts */
    val accountsAvailable: Boolean = true,
    /** Whether this edition has Pro, which the account entry is then named after */
    val proAvailable: Boolean = true,

    /** Whether someone is signed in, which importing a folder needs */
    val isSignedIn: Boolean = false,
    /** Where importing a folder of tab files stands */
    val folderImport: FolderImportState = FolderImportState(),

    /** From 0 to 1 (0 when there's none) */
    val importProgress: Float = 0f,
    /** Whether to ask if the settings in the backup just picked should be restored too ([HomeViewModel.confirmImport]) */
    val askToRestoreSettings: Boolean = false,
    /** The message to show the user, or null; cleared once shown */
    val userMessage: UserMessage? = null,
    /** The songs picked from Favorites or Popular */
    val selection: SongSelectionUiState = SongSelectionUiState(),
    /** The user's tags on each song, by its tab's ID, which the lists show */
    val tagsOfTabs: Map<String, List<SongTag>> = emptyMap(),
    /** What moderators answered about the user's tabs and fixes that the user hasn't seen, latest first; the menu says so */
    val newResponses: List<ReviewResponse> = emptyList(),
    /** How many unfinished tabs are saved on this device, which the menu links to if there are any; 0 without accounts, whose tabs are written on the website */
    val draftCount: Int = 0,

    /**
     * The device storage was full when the app started, so it runs on an in-memory copy of the saved
     * playlists and nothing the user changes is saved
     */
    val storageFull: Boolean = false,
) {
    /** The tabs [newResponses] is about, which the lists mark */
    val newResponseTabIds: Set<String> = newResponses.mapTo(mutableSetOf()) { it.tabId }

    /** Whether the menu has the account entry, which only editions with accounts have */
    val showAccount: Boolean get() = accountsAvailable

    /** Importing a tab file needs sign-in to submit */
    val showImportTab: Boolean get() = accountsAvailable

    /** Null for the app's own create screen */
    val createTabOnWebUrl: String? get() = if (accountsAvailable) null else CreateOnWeb.CREATE
    /** Whether Send feedback is an email (without accounts) rather than the feedback form */
    val sendsFeedbackByEmail: Boolean get() = !accountsAvailable

    /**
     * The edition without accounts is the free software one (F-Droid, GitHub Releases), which isn't
     * on Google Play.
     */
    val showLeaveReview: Boolean get() = accountsAvailable
}

/** The device storage, as the home screen's storage full banner needs it */
interface StorageStatus {
    /** Whether the app is running on an in-memory copy of the saved data because storage was full when it started */
    val startedFull: Boolean
    /** Whether storage is still too full to open the saved database */
    fun isFull(): Boolean
    /** Restarts the app, so it opens the saved database */
    fun restartApp()

    /** Storage that was never full */
    object Available : StorageStatus {
        override val startedFull = false
        override fun isFull() = false
        override fun restartApp() {}
    }
}

/** The home screen: Favorites, Popular, the user's playlists, and the main menu's actions */
class HomeViewModel(
    /** The search bar's suggestions, and the drafts */
    tabs: TabRepository,
    /** Favorites, Popular and the user's playlists, and backups of them */
    private val playlists: PlaylistRepository,
    /** The user's tags for songs */
    private val tags: TagRepository,
    /** Finds songs by tag and play history, for the search bar */
    localSearch: LocalSearch,
    /** The searches the user saved, which are listed with the playlists */
    private val savedSearches: SavedSearchRepository,
    /** When and how often songs were played, to sort Favorites by */
    private val playHistory: PlayHistoryRepository,
    /** The signed in account, for its Pro status and email */
    private val account: AccountRepository,
    /** The sort orders and other settings this screen shows and changes */
    private val settings: SettingsRepository,
    /** What moderators answered about the user's tabs and fixes */
    reviews: ReviewResponseRepository,
    /** Where backup files are read and written and feedback is sent, which block */
    private val ioDispatcher: CoroutineDispatcher = Dispatchers.IO,
    /** Whether storage is full, for the storage full banner */
    private val storage: StorageStatus = StorageStatus.Available,
    /** Sends the feedback the user writes in the main menu */
    private val feedback: FeedbackSender,
    /** The backup files the user picks to import from or export to */
    private val documents: DocumentFiles,
    /** Imports folders of tab files */
    private val folderImporter: FolderImporter,
    /** What this language calls the "Recently played" saved search, to sort and search by */
    private val recentlyPlayedName: String = "Recently played",
    /** The time */
    private val clock: Clock = Clock.System,
) : ViewModel() {

    /** This screen's own import or export progress (0 to 1), message to show, and backup waiting for the user to say whether to restore its settings */
    private data class Progress(
        val importProgress: Float = 0f,
        val userMessage: UserMessage? = null,
        val pendingImport: PlaylistBackup.ReadResult.Success? = null,
    )

    /** The parts of [state] that don't fit in its other groups */
    private data class Extras(val import: Progress, val playlistQuery: String, val newResponses: List<ReviewResponse>, val drafts: List<DraftSummary>, val searches: List<SavedSearchDetails>)

    /** This screen's own progress and message; its message is shown before the running import's */
    private val progress = MutableStateFlow(Progress())

    /** The songs picked from Favorites or Popular */
    private val selection = SongSelection(playlists, tags, viewModelScope)

    /** What the user is searching their playlists for */
    private val playlistQuery = MutableStateFlow("")

    /** Popular in the order the user chose, which can be the newly added songs instead */
    @OptIn(ExperimentalCoroutinesApi::class)
    private val popular: Flow<SongListUiState> = settings.observe { it.popularSort }.flatMapLatest { sortBy ->
        popularList(sortBy).loaded.map { listPopular(it, sortBy) }
    }

    init {
        // Popular's entries are all replaced each time it refreshes or shows the newly added songs instead, so
        // songs picked from it stay picked by their tab
        selection.follow(popular.map { it.songs })
        selection.unpickRemovedFrom(playlists.observePlaylistTabs(Playlist.FAVORITES_PLAYLIST_ID))
        viewModelScope.launch {
            settings.observe { it.popularSort }.collectLatest { if (it == SortBy.NewlyAdded) playlists.newlyAdded.loadFirst() }
        }
    }

    /** The songs Popular shows sorted by [sortBy] */
    private fun popularList(sortBy: SortBy): PagedSongs = if (sortBy == SortBy.NewlyAdded) playlists.newlyAdded else playlists.popular

    /** What Favorites is filtered by, or null while the filter is closed */
    private val favoritesFilter = MutableStateFlow<SongFilter?>(null)

    /** The plays Favorites is sorted by, and since when: a song that moved as soon as it was played would take the list with it */
    private class HeldPlays(val plays: SongPlays, val since: Instant)

    /** The plays Favorites is sorted by, or null to sort by the latest */
    private val heldPlays = MutableStateFlow<HeldPlays?>(null)

    /** How to sort Favorites */
    private class FavoritesOrder(
        val sortBy: SortBy,
        val options: List<SortBy>,
        /** The plays to sort by */
        val sortedPlays: SongPlays = SongPlays(),
        /** The plays to show, or null to show none */
        val shownPlays: SongPlays? = null,
    )

    /** How to sort Favorites: as the user chose, or by date added if that needs a play history and none is kept */
    @OptIn(ExperimentalCoroutinesApi::class)
    private val favoritesOrder: Flow<FavoritesOrder> = combine(settings.observe { it.favoritesSort }, playHistory.keepsHistory) { chosen, keepsHistory ->
        val options = SortBy.forFavorites(keepsHistory)
        FavoritesOrder(chosen.takeIf { it in options } ?: Settings().favoritesSort, options)
    }.flatMapLatest { order ->
        if (!order.sortBy.usesPlayHistory) return@flatMapLatest flowOf(order)
        combine(playHistory.songPlays, heldPlays) { latest, held ->
            val sorted = held?.plays?.takeUnless { it.isForgottenIn(latest) }
                ?: latest.also { heldPlays.value = HeldPlays(it, clock.now()) }
            FavoritesOrder(order.sortBy, order.options, sorted, latest)
        }
    }

    /** All the favorites, [songs], in [order] */
    private fun listFavorites(songs: List<PlaylistTab>, order: FavoritesOrder) = SongListUiState(
        songs = sortSongs(songs, order.sortBy, order.sortedPlays),
        sortBy = order.sortBy,
        sortOptions = order.options,
        lastPlayed = order.shownPlays?.takeIf { order.sortBy == SortBy.NotPlayedRecently }?.let { plays ->
            buildMap { for (song in songs) plays.lastPlayed(song.tab)?.let { put(song.tab.tabId, it) } }
        },
        timesPlayed = order.shownPlays?.takeIf { order.sortBy == SortBy.MostPlayed }?.let { plays -> songs.associate { it.tab.tabId to plays.count(it.tab) } },
    )

    /** Favorites, sorted, and filtered while the filter is open */
    @OptIn(ExperimentalCoroutinesApi::class)
    private val favorites: Flow<SongListUiState> = favoritesFilter.map { it != null }.distinctUntilChanged().flatMapLatest { filtering ->
        val songs = playlists.observePlaylistTabs(Playlist.FAVORITES_PLAYLIST_ID)
        if (!filtering) {
            combine(songs, favoritesOrder, ::listFavorites)
        } else {
            combine(
                songs, favoritesOrder, favoritesFilter.filterNotNull(),
                combine(playlists.observePlaylists(), playlists.observeTabsInUserPlaylists(), ::Pair),
                combine(tags.tags, tags.tabsByTag, ::Pair),
                ::filterFavorites,
            )
                .flowOn(ioDispatcher) // finding lyrics reads every tab
        }
    }

    /** Favorites with the songs that match [filter], in [order] */
    private fun filterFavorites(
        songs: List<PlaylistTab>, order: FavoritesOrder, filter: SongFilter, playlists: Pair<List<Playlist>, Map<Int, Set<String>>>, tags: Pair<List<SongTag>, Map<Int, Set<String>>>,
    ): SongListUiState {
        val (allPlaylists, tabsInPlaylists) = playlists
        val (allTags, tabsByTag) = tags
        val titles = allPlaylists.associate { it.playlistId to it.title }
        val tagsById = allTags.associateBy { it.tagId }
        // a playlist or tag that's gone, or can't be shown, can't be unpicked either
        val shownFilter = filter.copy(picked = filter.picked.filterTo(LinkedHashSet()) {
            when (it) {
                is FilterValue.InPlaylist -> it.playlistId in titles
                is FilterValue.WithTag -> it.tagId in tagsById
                else -> true
            }
        })
        val list = listFavorites(songs, order)
        val all = list.songs
        val filtered = all.filterSongs(shownFilter, tabsInPlaylists.filterKeys { it in titles }, tabsByTag.filterKeys { it in tagsById }) { it.tab }
        val more = (shownFilter.picked.singleOrNull() as? FilterValue.InPlaylist)?.takeIf { filter.text.isBlank() }?.let { value ->
            val count = (tabsInPlaylists[value.playlistId].orEmpty() - songs.mapTo(HashSet()) { it.tab.tabId }).size
            SongFilterUiState.MoreInPlaylist(value.playlistId, titles.getValue(value.playlistId), count).takeIf { count > 0 }
        }
        return list.copy(
            songs = filtered.songs,
            filter = SongFilterUiState(filter.text, filtered.options, titles, tagsById, filtered.songs.size, all.size, more),
            allSongs = all,
        )
    }

    /** The song lists, playlists, settings and selection, before the account, sharing and progress are added */
    private val songLists = combine(
        favorites,
        popular,
        playlists.observePlaylists(),
        settings.settings,
        selection.picks,
    ) { favorites, popular, playlistList, settings, picks ->
        HomeUiState(
            favorites = favorites,
            popular = popular,
            playlists = sortPlaylists(playlistList, settings.playlistSort),
            playlistsSortBy = settings.playlistSort,
            appTheme = settings.appTheme,
            fontStyle = settings.fontStyle,
            showImportTabFormats = !settings.importTabFormatsDismissed,
            selection = picks.uiState(favorites.allSongs + popular.songs, removable = favorites.allSongs, favorites.allSongs.mapTo(HashSet()) { it.tab.tabId }),
        )
    }

    /**
     * The import runs in the app's scope, so it carries on (and is shown here) after the screen that
     * started it is gone.
     */
    private val runningImport = playlists.importStatus.map { status ->
        when (status) {
            is ImportStatus.Running -> Progress(importProgress = status.progress.coerceAtLeast(JUST_VISIBLE_PROGRESS))
            is ImportStatus.Finished -> Progress(userMessage = status.result.toUserMessage())
            ImportStatus.Failed -> Progress(userMessage = UserMessage(Message.PlaylistImportExportUnexpectedError, isError = true))
            ImportStatus.Idle -> Progress()
        }
    }

    /** The message that a saved search was deleted, which offers to bring it back */
    private val deletedSearch: Flow<UserMessage?> = savedSearches.lastDeleted.map { deleted ->
        deleted?.let { UserMessage(Message.SavedSearchDeleted, action = UserMessage.Action.UndoDelete) }
    }

    /** [runningImport], with the message about a deleted saved search shown after the import's */
    private val runningMessages = combine(runningImport, deletedSearch) { import, deleted ->
        if (import.userMessage == null) import.copy(userMessage = deleted) else import
    }

    /** The song lists with their tags and the import of a folder */
    private val listsAndFolderImport = combine(songLists, folderImporter.state, tags.tagsOfTabs) { state, folderImport, tagsOfTabs -> state.copy(folderImport = folderImport, tagsOfTabs = tagsOfTabs) }

    /** What the home screen shows */
    val state: StateFlow<HomeUiState> = combine(
        listsAndFolderImport,
        combine(playlists.sharedSyncIds, playlists.sharedWithPeopleSyncIds) { link, people -> link to people },
        combine(account.isPlus, account.currentUser, ::Pair),
        progress,
        combine(runningMessages, playlistQuery, reviews.unread, tabs.drafts, savedSearches.searches, ::Extras),
    ) { state, (shared, withPeople), (isPlus, user), progress, (import, query, newResponses, drafts, searches) ->
        state.copy(
            draftCount = if (account.accountsAvailable) drafts.size else 0,
            newResponses = newResponses,
            playlists = filterPlaylists(state.playlists, query),
            playlistItems = listPlaylists(filterPlaylists(state.playlists, query), filterSearches(searches, query, recentlyPlayedName), state.playlistsSortBy, recentlyPlayedName),
            savedSearchCount = searches.size,
            playlistQuery = query,
            playlistCount = state.playlists.size,
            sharedPlaylistSyncIds = shared,
            playlistsSharedWithPeople = withPeople,
            isPlus = isPlus,
            accountEmail = user?.email,
            isSignedIn = user != null,
            importProgress = listOf(import.importProgress, progress.importProgress, state.folderImport.progress()).firstOrNull { it > 0f } ?: 0f,
            askToRestoreSettings = progress.pendingImport != null,
            // onUserMessageShown clears them in the same order
            userMessage = progress.userMessage ?: import.userMessage,
            storageFull = storage.startedFull,
            accountsAvailable = account.accountsAvailable,
            proAvailable = account.proAvailable,
        )
    }.stateIn(
        viewModelScope,
        SharingStarted.WhileSubscribed(5_000),
        HomeUiState(
            favorites = SongListUiState(sortBy = Settings().favoritesSort, isLoading = true),
            popular = SongListUiState(sortBy = Settings().popularSort, isLoading = true),
            storageFull = storage.startedFull,
            accountsAvailable = account.accountsAvailable,
            proAvailable = account.proAvailable,
        ),
    )

    /** The home screen's search bar */
    val tabSearchBarViewModel = TabSearchBarViewModel(tabs = tabs, tags = tags, localSearch = localSearch, settings = settings, scope = viewModelScope)

    /** Restarts on the saved database if storage has been freed, or else says it's still full */
    fun onStorageFullTryAgain() {
        if (storage.isFull()) {
            progress.update { it.copy(userMessage = UserMessage(Message.StorageStillFull, isError = true)) }
        } else {
            storage.restartApp()
        }
    }

    /** Saves [style] as the font tab content is shown in */
    fun setTextStyle(style: FontStyle) {
        viewModelScope.launch { settings.setFontStyle(style) }
    }

    /** Import tab opens the file picker straight away from now on, without saying which files it reads */
    fun dismissImportTabFormats() {
        viewModelScope.launch { settings.setImportTabFormatsDismissed(true) }
    }

    /** Saves the order of Favorites, and sorts them by the latest plays if that's the order, also when it already was */
    fun sortFavorites(sortBy: SortBy) {
        heldPlays.value = null
        viewModelScope.launch { settings.setFavoritesSort(sortBy) }
    }

    /** The screen came to the front. Favorites are sorted by the latest plays if they last were longer than [ORDER_KEPT_FOR] ago. */
    fun onShown() {
        heldPlays.update { held -> held?.takeIf { clock.now() - it.since < ORDER_KEPT_FOR } }
    }

    /** Opens the filter of Favorites, with nothing picked or typed */
    fun openFavoritesFilter() {
        if (favoritesFilter.value != null) return
        favoritesFilter.value = SongFilter()
        UsageMetrics.songFilterOpened("favorites")
    }

    /** Closes the filter of Favorites, which shows every song again */
    fun closeFavoritesFilter() {
        favoritesFilter.value = null
    }

    /** Shows only the favorites that match [text] and the picked values */
    fun setFavoritesFilterText(text: String) = favoritesFilter.update { it?.copy(text = text) }

    /** Picks [value] to filter Favorites by, or unpicks it */
    fun toggleFavoritesFilter(value: FilterValue) {
        val filter = favoritesFilter.value ?: return
        if (value !in filter.picked) UsageMetrics.songFilterPicked("favorites", value.group.metricName)
        favoritesFilter.value = filter.toggled(value)
    }

    /** Unpicks every value and empties the text, leaving the filter open */
    fun clearFavoritesFilter() = favoritesFilter.update { it?.let { SongFilter() } }

    /** Saves the order of Popular */
    fun sortPopular(sortBy: SortBy) {
        viewModelScope.launch { settings.setPopularSort(sortBy) }
    }

    /** Saves the order of the playlists */
    fun sortPlaylists(sortBy: PlaylistsSortBy) {
        viewModelScope.launch { settings.setPlaylistSort(sortBy) }
    }

    /** Shows only the playlists with every word of [query] in their title or description */
    fun searchPlaylists(query: String) {
        playlistQuery.value = query
    }

    /** Creates an empty playlist */
    fun createPlaylist(title: String, description: String) {
        val tag = TAG
        playlists.edit { createUserPlaylist(title, description, from = "home", logTag = tag) }
    }

    /** Deletes one of the user's playlists and its entries */
    fun deletePlaylist(playlistId: Int) {
        playlists.edit { deletePlaylist(playlistId) }
    }

    /** Removes a song from Favorites */
    fun removeFavorite(entry: PlaylistEntry) {
        playlists.edit { removeEntry(entry) }
    }

    /**
     * Fetches the Popular list again, returning once it's done; a failure is shown in [HomeUiState.userMessage].
     * Cancelling the caller (the list's refresh indicator went away) doesn't stop the fetch.
     */
    suspend fun refreshPopular() {
        viewModelScope.launch {
            val problem = try {
                popularList(settings.current().popularSort).refresh()
                null
            } catch (ex: CancellationException) {
                throw ex
            } catch (ex: TabsBackend.NoInternetException) {
                Message.SearchNoInternet
            } catch (ex: Exception) {
                ErrorReports.unexpected(TAG, "Couldn't refresh the Popular list: ${ex.message}", ex, "playlist.top_tabs")
                Message.SharingNoInternet
            }
            if (problem != null) progress.update { it.copy(userMessage = UserMessage(problem, isError = true)) }
        }.join()
    }

    /** Fetches more songs for the end of Popular ([SongListUiState.more]), also after that failed */
    fun loadMorePopular() {
        if (state.value.popular.more?.loadingState is LoadingState.Loading) return
        viewModelScope.launch { popularList(settings.current().popularSort).loadMore() }
    }

    /** So returning to the screen or rotating it doesn't count again */
    private var viewedPage: HomePage? = null

    /** Records that the user viewed home page [page], once until they move to another page */
    fun onPageViewed(page: HomePage) {
        if (page == viewedPage) return
        viewedPage = page
        UsageMetrics.homePageViewed(page.metricName)
    }

    /** Picks the song in playlist entry [entryId] in Favorites or Popular, or unpicks it */
    fun toggleSongSelected(entryId: Int) = selection.toggle(entryId)

    /** Picks the songs in playlist entries [entryIds], beside those already picked */
    fun selectSongs(entryIds: Collection<Int>) = selection.select(entryIds)

    /** Unpicks every song */
    fun clearSongSelection() = selection.clear()

    /** Creates a playlist from the picked songs' checklist, which then shows in it */
    fun createPlaylistForSelectedSongs(title: String, description: String) = selection.createPlaylist(title, description)

    /** Adds the picked songs to the playlists [add] and removes them from [remove]; Favorites first, if songs are picked from both lists */
    fun changeSelectedSongsPlaylists(add: List<Playlist>, remove: List<Playlist>) {
        val state = state.value
        selection.changePlaylists(add, remove, state.favorites.allSongs + state.popular.songs) { message ->
            progress.update { it.copy(userMessage = message) }
        }
    }

    /** Adds tags to the picked songs and removes others from them */
    fun changeSelectedSongsTags(change: TagRepository.Change) {
        val state = state.value
        selection.changeTags(change, state.favorites.allSongs + state.popular.songs) { message -> progress.update { it.copy(userMessage = message) } }
    }

    /** Adds the picked songs that aren't in Favorites yet to it */
    fun addSelectedSongsToFavorites() = selection.addToFavorites(state.value.popular.songs) { message ->
        progress.update { it.copy(userMessage = message) }
    }

    /** Removes the songs picked from Favorites from it */
    fun removeSelectedSongs() = selection.removeFrom(state.value.favorites.allSongs)

    /** Writes Favorites and the user's playlists (not Popular), and the settings if [includeSettings], to the backup file [destinationFile] */
    fun exportPlaylists(destinationFile: String, includeSettings: Boolean) {
        // An export is too quick to measure, so the bar only shows its steps: started, read, written.
        progress.update { it.copy(importProgress = 0.2f) }
        viewModelScope.launch {
            val message = try {
                val backup = playlists.exportBackup(includeSettings)
                progress.update { it.copy(importProgress = 0.8f) }
                withContext(ioDispatcher) { documents.write(destinationFile, backup.encodeToByteArray()) }
                progress.update { it.copy(importProgress = 1f) }
                delay(EXPORT_FINISHED_SHOWN_MS)
                UsageMetrics.exportFinished("playlists", "json", UsageMetrics.Outcome.SUCCESS)
                UserMessage(Message.PlaylistExportSuccess, file = UserMessage.SavedFile(destinationFile, UserMessage.SavedFile.TEXT))
            } catch (ex: CancellationException) {
                throw ex
            } catch (ex: Exception) {
                ErrorReports.unexpected(TAG, "Unexpected error during playlist export: ${ex.message}", ex, "playlist.export")
                UsageMetrics.exportFinished("playlists", "json", UsageMetrics.Outcome.ERROR)
                UserMessage(Message.PlaylistImportExportUnexpectedError, isError = true)
            }
            progress.update { it.copy(importProgress = 0f, userMessage = message) }
        }
    }

    /**
     * Imports the backup [sourceFile], or first asks whether to restore its settings if it has any
     * ([HomeUiState.askToRestoreSettings]). The import itself runs in the app's scope (see [PlaylistRepository.startImport]), so it carries
     * on if this screen closes or the screen turns off.
     */
    fun importPlaylists(sourceFile: String) {
        progress.update { it.copy(importProgress = JUST_VISIBLE_PROGRESS) }
        viewModelScope.launch {
            val message = try {
                startImportFromFile(sourceFile)
            } catch (ex: CancellationException) {
                throw ex
            } catch (ex: Exception) {
                ErrorReports.unexpected(TAG, "Unexpected error during playlist import: ${ex.message}", ex, "playlist.import")
                UserMessage(Message.PlaylistImportExportUnexpectedError, isError = true)
            }
            // from here, the import's progress and outcome come from the repository
            progress.update { it.copy(importProgress = 0f, userMessage = message) }
        }
    }

    /** Imports the backup waiting for the answer to [HomeUiState.askToRestoreSettings], with its settings if [restoreSettings] */
    fun confirmImport(restoreSettings: Boolean) {
        val backup = progress.value.pendingImport ?: return
        val hasNothingToImport = !restoreSettings && !backup.hasSongs
        progress.update { it.copy(pendingImport = null, userMessage = if (hasNothingToImport) nothingImportedMessage(backup) else it.userMessage) }
        if (!hasNothingToImport) playlists.startImport(backup.playlists, backup.settings.takeIf { restoreSettings }, backup.tags, backup.searches)
    }

    /** Imports nothing from the backup waiting for the answer to [HomeUiState.askToRestoreSettings] */
    fun cancelImport() = progress.update { it.copy(pendingImport = null) }

    /** The message telling the user why nothing was imported, or null if the import started or waits for [confirmImport] */
    private suspend fun startImportFromFile(sourceFile: String): UserMessage? {
        val fileContent = try {
            withContext(ioDispatcher) { documents.readText(sourceFile) }
        } catch (ex: CancellationException) {
            throw ex
        } catch (ex: Exception) {
            AppLog.w(TAG, "Couldn't read the playlist import file: ${ex.message}", ex)
            null
        }

        val backup = PlaylistBackup.read(fileContent)
        if (backup is PlaylistBackup.ReadResult.Success && backup.settings != null) {
            progress.update { it.copy(pendingImport = backup) }
            return null
        }
        if (backup !is PlaylistBackup.ReadResult.Success || !backup.hasSongs) {
            AppLog.w(TAG, "Nothing to import from the playlist import file: $backup")
            return nothingImportedMessage(backup)
        }

        playlists.startImport(backup.playlists, tags = backup.tags, searches = backup.searches)
        return null
    }

    /** Looks for tab files in the folder the user picked; [HomeUiState.folderImport] then asks them to confirm */
    fun scanFolder(folder: String) = folderImporter.scan(folder)

    /** Imports the files [scanFolder] found, as private tabs in a new playlist */
    fun importFolder() = folderImporter.start()

    /** Ends the import of a folder after the file it's on, keeping what's imported */
    fun cancelFolderImport() = folderImporter.cancel()

    /** The user closed what [HomeUiState.folderImport] said, before or after an import */
    fun onFolderImportClosed() = folderImporter.onClosed()

    /** Sends the user's feedback, with the screenshot if they kept it; does nothing if [message] is blank */
    fun sendFeedback(message: String, email: String?, screenshot: Screenshot?) =
        viewModelScope.launchFeedback(feedback, account, ioDispatcher, message, email, screenshot) { progress.update { state -> state.copy(userMessage = it) } }

    /** Called once the screen has shown the user message, so it isn't shown again */
    fun onUserMessageShown() {
        // this screen's own message is shown before the import's (see [state]), so it's the one that was shown
        if (progress.value.userMessage != null) {
            progress.update { it.copy(userMessage = null) }
        } else if (playlists.importStatus.value.let { it is ImportStatus.Finished || it is ImportStatus.Failed }) {
            playlists.onImportOutcomeShown()
        } else {
            savedSearches.onDeletedShown()
        }
    }

    /** Deletes the saved search with [id], which the message then offers to undo */
    fun deleteSavedSearch(id: Int) = savedSearches.edit { delete(id) }

    /** Does what the message's button says */
    fun onUserMessageAction(action: UserMessage.Action) {
        if (action != UserMessage.Action.UndoDelete) return
        val deleted = savedSearches.lastDeleted.value ?: return
        savedSearches.edit { restore(deleted) }
    }

    companion object {
        /** The least progress shown while an import runs, so it's seen to have started */
        private const val JUST_VISIBLE_PROGRESS = 0.05f

        /** How long the full progress bar stays after an export, so it's seen to finish */
        private const val EXPORT_FINISHED_SHOWN_MS = 700L

        /** How far the import of a folder is, from 0 to 1; 0 while there's none */
        private fun FolderImportState.progress(): Float =
            if (stage == FolderImportState.Stage.Running) (doneCount.toFloat() / fileCount).coerceAtLeast(JUST_VISIBLE_PROGRESS) else 0f

        /** How long songs stay where they are after they're played, which is long enough to go through the list in one sitting */
        val ORDER_KEPT_FOR: Duration = 4.hours

        /** Popular in [sortBy]'s order */
        private fun listPopular(popular: PagedSongs.Loaded, sortBy: SortBy): SongListUiState {
            // by views as the server ranks them, not by votes: more songs then go at the end
            val asRanked = sortBy == SortBy.Popularity || sortBy == SortBy.NewlyAdded
            val loadingState = when (popular.nextPage) {
                PagedSongs.NextPage.None -> null
                PagedSongs.NextPage.Ready -> LoadingState.NotStarted
                PagedSongs.NextPage.Loading -> LoadingState.Loading
                PagedSongs.NextPage.Offline -> LoadingState.Error(Message.SearchNoInternet)
                PagedSongs.NextPage.Failed -> LoadingState.Error(Message.SharingNoInternet)
            }
            return SongListUiState(
                songs = if (asRanked) popular.songs else sortSongs(popular.songs, sortBy),
                sortBy = sortBy,
                sortOptions = SortBy.FOR_POPULAR,
                // Popular's own first page comes from refreshing, not from loading more
                more = loadingState?.takeIf { popular.songs.isNotEmpty() || sortBy == SortBy.NewlyAdded }?.let { MoreSongsUiState(it, loadsAtEnd = asRanked) },
            )
        }

        /** [songs] in [sortBy]'s order. By when they were last played, one [plays] doesn't have counts from when it was added, so a new one isn't first. */
        fun sortSongs(songs: List<PlaylistTab>, sortBy: SortBy, plays: SongPlays = SongPlays()): List<PlaylistTab> = when (sortBy) {
            SortBy.Name -> songs.sortedWith(compareBy(String.CASE_INSENSITIVE_ORDER) { it.tab.songName })
            SortBy.Popularity -> songs.sortedByDescending { it.tab.votes }
            SortBy.ArtistName -> songs.sortedWith(compareBy(String.CASE_INSENSITIVE_ORDER) { it.tab.artistName })
            SortBy.DateAdded -> songs.sortedByDescending { it.entry.dateAdded }
            SortBy.NotPlayedRecently -> songs.sortedWith(compareBy({ plays.lastPlayed(it.tab) ?: it.entry.dateAdded }, { it.entry.dateAdded }))
            SortBy.MostPlayed -> songs.sortedWith(compareByDescending<PlaylistTab> { plays.count(it.tab) }.thenByDescending { plays.lastPlayed(it.tab) ?: it.entry.dateAdded })
            SortBy.NewlyAdded -> songs // the server's order
        }

        /** The playlists with every word of [query] in their title or description, ignoring case; all of them if it's blank */
        fun filterPlaylists(playlists: List<Playlist>, query: String): List<Playlist> {
            val words = query.split(' ', '\t', '\n').filter { it.isNotEmpty() }
            if (words.isEmpty()) return playlists
            return playlists.filter { playlist ->
                words.all { word ->
                    playlist.title.contains(word, ignoreCase = true) || playlist.description.contains(word, ignoreCase = true)
                }
            }
        }

        /** The saved searches with every word of [query] in their name, what was typed or their tags; [recentlyPlayedName] is what one without a name is called */
        fun filterSearches(searches: List<SavedSearchDetails>, query: String, recentlyPlayedName: String): List<SavedSearchDetails> {
            val words = query.split(' ', '\t', '\n').filter { it.isNotEmpty() }
            if (words.isEmpty()) return searches
            return searches.filter { details ->
                val texts = details.tagNames + (details.search.name ?: recentlyPlayedName) + details.search.query
                words.all { word -> texts.any { it.contains(word, ignoreCase = true) } }
            }
        }

        /** [playlists] and [searches] together in [sortBy]'s order; [recentlyPlayedName] is what a search without a name is called */
        fun listPlaylists(playlists: List<Playlist>, searches: List<SavedSearchDetails>, sortBy: PlaylistsSortBy, recentlyPlayedName: String): List<PlaylistsItem> {
            val items = playlists.map(PlaylistsItem::OfPlaylist) + searches.map(PlaylistsItem::OfSearch)
            return when (sortBy) {
                PlaylistsSortBy.Name -> items.sortedWith(compareBy(String.CASE_INSENSITIVE_ORDER) {
                    when (it) {
                        is PlaylistsItem.OfPlaylist -> it.playlist.title
                        is PlaylistsItem.OfSearch -> it.details.search.name ?: recentlyPlayedName
                    }
                })
                PlaylistsSortBy.DateAdded -> items.sortedByDescending {
                    when (it) {
                        is PlaylistsItem.OfPlaylist -> it.playlist.dateCreated
                        is PlaylistsItem.OfSearch -> it.details.search.dateCreated
                    }
                }
                PlaylistsSortBy.DateModified -> items.sortedByDescending {
                    when (it) {
                        is PlaylistsItem.OfPlaylist -> it.playlist.dateModified
                        is PlaylistsItem.OfSearch -> it.details.search.dateModified
                    }
                }
            }
        }

        /** [playlists] in [sortBy]'s order */
        fun sortPlaylists(playlists: List<Playlist>, sortBy: PlaylistsSortBy): List<Playlist> = when (sortBy) {
            PlaylistsSortBy.Name -> playlists.sortedWith(compareBy(String.CASE_INSENSITIVE_ORDER) { it.title })
            PlaylistsSortBy.DateAdded -> playlists.sortedByDescending { it.dateCreated }
            PlaylistsSortBy.DateModified -> playlists.sortedByDescending { it.dateModified }
        }
    }
}
