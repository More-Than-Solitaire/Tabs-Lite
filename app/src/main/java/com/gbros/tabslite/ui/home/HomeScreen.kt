package com.gbros.tabslite.ui.home

import androidx.compose.ui.res.pluralStringResource
import com.gbros.tabslite.ui.common.FilterHeader
import com.gbros.tabslite.ui.common.FindFieldState
import com.gbros.tabslite.ui.common.SongFilterActions
import com.gbros.tabslite.ui.common.SongFilterRow
import com.gbros.tabslite.ui.common.SongFilterSummary
import com.gbros.tabslite.ui.common.SongListHeader
import com.gbros.tabslite.ui.common.SortByDropdown
import com.gbros.tabslite.ui.common.label
import com.gbros.tabslite.ui.common.rememberFindFieldState
import com.gbros.tabslite.ui.common.UserMessage
import com.gbros.tabslite.data.search.SearchDefinition
import com.gbros.tabslite.ui.common.SongSelectionTagsDialog
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.size
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.material3.Badge
import com.gbros.tabslite.ui.common.SongSelectionPlaylistsDialog
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.PagerState
import androidx.compose.foundation.text.TextAutoSize
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.FavoriteBorder
import androidx.compose.material.icons.filled.GraphicEq
import androidx.compose.material.icons.filled.Person
import androidx.compose.material.icons.outlined.Person
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationRail
import androidx.compose.material3.NavigationRailItem
import androidx.compose.material3.PrimaryTabRow
import androidx.compose.material3.Tab
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.InputMode
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalInputModeManager
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.res.vectorResource
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.zIndex
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.navigation.NavController
import androidx.navigation.NavDestination.Companion.hasRoute
import androidx.navigation.NavGraphBuilder
import androidx.navigation.compose.composable
import com.gbros.tabslite.R
import com.gbros.tabslite.utilities.LocalIsTv
import com.gbros.tabslite.appContainer
import com.gbros.tabslite.isStorageFull
import com.gbros.tabslite.platform.EditionServices
import com.gbros.tabslite.restartApp
import com.gbros.tabslite.ui.common.LIST_PANE_WIDTH
import com.gbros.tabslite.ui.common.PhoneAndTabletPreviews
import com.gbros.tabslite.ui.common.PlaylistsSortBy
import com.gbros.tabslite.ui.common.SongSelectionActions
import com.gbros.tabslite.ui.common.SongSelectionRemoveDialog
import com.gbros.tabslite.ui.common.SongSelectionTopBar
import com.gbros.tabslite.LoadingState
import com.gbros.tabslite.ui.common.SortBy
import com.gbros.tabslite.ui.common.TabListDetail
import com.gbros.tabslite.ui.common.TabPane
import com.gbros.tabslite.ui.common.TabTarget
import com.gbros.tabslite.ui.common.UserMessageSnackbarHost
import com.gbros.tabslite.ui.common.WindowSize
import com.gbros.tabslite.ui.common.currentWindowSize
import com.gbros.tabslite.ui.search.TabsSearchBar
import com.gbros.tabslite.ui.search.TabsSearchBarState
import com.gbros.tabslite.ui.search.rememberTabsSearchBarState
import com.gbros.tabslite.ui.theme.AppTheme
import com.gbros.tabslite.data.playlist.PlaylistTab
import com.gbros.tabslite.utilities.Screenshot
import com.gbros.tabslite.utilities.UsageMetrics.TabSource
import com.gbros.tabslite.utilities.hasMicrophone
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.serialization.Serializable

/** The home screen, where the app starts */
@Serializable
data object HomeRoute

/** The width of a Material navigation rail, which Home shows on tablet-sized windows */
private val NAVIGATION_RAIL_WIDTH = 80.dp

/** The sizes a page's name on its tab shrinks through until it fits; the largest is what tabs use by default */
private val TabNameSize = TextAutoSize.StepBased(minFontSize = 8.sp, maxFontSize = 14.sp, stepSize = 0.5.sp)

/** Goes back to Home, or opens it if it isn't on the back stack */
fun NavController.popUpToHome() {
    // popBackStack also returns false when already on Home, which would open a second one over it
    if (currentDestination?.hasRoute<HomeRoute>() == true) return
    if (!popBackStack(route = HomeRoute, inclusive = false)) {
        navigate(HomeRoute)
    }
}

/** Registers the home screen's destination */
fun NavGraphBuilder.homeScreen(
    onNavigateToSearch: (SearchDefinition) -> Unit,
    onNavigateToTab: (String, TabSource) -> Unit,
    onNavigateToPlaylist: (Int) -> Unit,
    onNavigateToSavedSearch: (Int) -> Unit,
    onNavigateToPlaylistEntry: (Int, TabSource?) -> Unit,
    onNavigateToCreateTab: (importUri: String?) -> Unit,
    onNavigateToAccount: () -> Unit,
    onNavigateToTuner: () -> Unit,
    onNavigateToAdvancedSettings: () -> Unit,
    onNavigateToReviewResponses: () -> Unit,
    onNavigateToDrafts: () -> Unit,
    /** Shows a tab beside the lists on a wide window */
    tabPane: TabPane? = null,
) {
    composable<HomeRoute> {
        val context = LocalContext.current
        val app = context.appContainer
        val recentlyPlayedName = stringResource(R.string.saved_search_recently_played)
        val viewModel = viewModel {
            // the application, not this activity, which the ViewModel outlives when it's recreated
            val appContext = context.applicationContext
            val storage = object : StorageStatus {
                override val startedFull = app.storageFull
                override fun isFull() = isStorageFull(appContext)
                override fun restartApp() = restartApp(appContext)
            }
            HomeViewModel(app.tabs, app.playlists, app.tags, app.localSearch, app.savedSearches, app.playHistory, app.account, app.settings, app.reviews, storage = storage, feedback = app.feedback, documents = app.documents, folderImporter = app.folderImporter, recentlyPlayedName = recentlyPlayedName)
        }
        val state by viewModel.state.collectAsStateWithLifecycle()
        LifecycleResumeEffect(viewModel) {
            viewModel.onShown()
            onPauseOrDispose {}
        }
        LaunchedEffect(viewModel) {
            // once the saved songs have been read, the app's start is done
            viewModel.state.first { !it.favorites.isLoading }
            EditionServices.reportFullyDisplayed()
        }
        val actions = remember(viewModel) {
            HomeActions(
                onSortFavorites = viewModel::sortFavorites,
                favoritesFilter = SongFilterActions(
                    onOpen = viewModel::openFavoritesFilter,
                    onClose = viewModel::closeFavoritesFilter,
                    onTextChange = viewModel::setFavoritesFilterText,
                    onToggle = viewModel::toggleFavoritesFilter,
                    onClear = viewModel::clearFavoritesFilter,
                ),
                onSortPopular = viewModel::sortPopular,
                onLoadMorePopular = viewModel::loadMorePopular,
                onSortPlaylists = viewModel::sortPlaylists,
                onSearchPlaylists = viewModel::searchPlaylists,
                onCreatePlaylist = viewModel::createPlaylist,
                onExportPlaylists = viewModel::exportPlaylists,
                onImportPlaylists = viewModel::importPlaylists,
                folderImport = FolderImportActions(
                    onScan = viewModel::scanFolder,
                    onStart = viewModel::importFolder,
                    onStop = viewModel::cancelFolderImport,
                    onClose = viewModel::onFolderImportClosed,
                ),
                onConfirmImport = viewModel::confirmImport,
                onCancelImport = viewModel::cancelImport,
                onSendFeedback = viewModel::sendFeedback,
                onDismissImportTabFormats = viewModel::dismissImportTabFormats,
                onStorageFullTryAgain = viewModel::onStorageFullTryAgain,
                onUserMessageShown = viewModel::onUserMessageShown,
                onUserMessageAction = viewModel::onUserMessageAction,
                onPageViewed = viewModel::onPageViewed,
            )
        }
        val selectionActions = remember(viewModel) {
            SongSelectionActions(
                onToggleSong = viewModel::toggleSongSelected,
                onSelectSongs = viewModel::selectSongs,
                onClear = viewModel::clearSongSelection,
                onCreatePlaylist = viewModel::createPlaylistForSelectedSongs,
                onChangePlaylists = viewModel::changeSelectedSongsPlaylists,
                onChangeTags = viewModel::changeSelectedSongsTags,
                onAddToFavorites = viewModel::addSelectedSongsToFavorites,
                onRemove = viewModel::removeSelectedSongs,
            )
        }
        val searchBar = rememberTabsSearchBarState(viewModel.tabSearchBarViewModel)
        // the list pane beside a tab has room for the navigation rail too
        TabListDetail(tabPane, listWidth = LIST_PANE_WIDTH + NAVIGATION_RAIL_WIDTH) { openTab ->
            HomeScreen(
                state = state,
                searchBar = searchBar,
                actions = actions,
                selectionActions = selectionActions,
                navigation = HomeNavigation(
                    toSearch = onNavigateToSearch,
                    toTab = { id, source -> openTab(TabTarget.Tab(id, source)) { onNavigateToTab(id, source) } },
                    toPlaylistEntry = { id, source -> openTab(TabTarget.PlaylistEntry(id, source)) { onNavigateToPlaylistEntry(id, source) } },
                    toPlaylist = onNavigateToPlaylist,
                    toSavedSearch = onNavigateToSavedSearch,
                    toCreateTab = onNavigateToCreateTab,
                    toAccount = onNavigateToAccount,
                    toTuner = onNavigateToTuner,
                    toAdvancedSettings = onNavigateToAdvancedSettings,
                    toReviewResponses = onNavigateToReviewResponses,
                    toDrafts = onNavigateToDrafts,
                ),
            )
        }
    }
}

/** What the home screen tells its [HomeViewModel], apart from picking songs ([SongSelectionActions]) */
class HomeActions(
    /** The user picked how to sort Favorites */
    val onSortFavorites: (SortBy) -> Unit = {},
    /** Filtering Favorites */
    val favoritesFilter: SongFilterActions = SongFilterActions(),
    /** The user picked how to sort Popular */
    val onSortPopular: (SortBy) -> Unit = {},
    /** The user got to the end of Popular, or asked for more songs there */
    val onLoadMorePopular: () -> Unit = {},
    /** The user picked how to sort the playlists */
    val onSortPlaylists: (PlaylistsSortBy) -> Unit = {},
    /** The user changed the text the playlists are filtered by */
    val onSearchPlaylists: (query: String) -> Unit = {},
    /** Creates a playlist */
    val onCreatePlaylist: (title: String, description: String) -> Unit = { _, _ -> },
    /** Writes a backup of the playlists, and of the settings if asked to, to the file the user picked (a URI) */
    val onExportPlaylists: (destinationFile: String, includeSettings: Boolean) -> Unit = { _, _ -> },
    /** Imports the backup file the user picked (a URI) */
    val onImportPlaylists: (sourceFile: String) -> Unit = {},
    /** Importing a folder of tab files */
    val folderImport: FolderImportActions = FolderImportActions(),
    /** The user answered [HomeUiState.askToRestoreSettings] */
    val onConfirmImport: (restoreSettings: Boolean) -> Unit = {},
    /** The user closed [HomeUiState.askToRestoreSettings]'s question, so nothing is imported */
    val onCancelImport: () -> Unit = {},
    /** Sends feedback from the feedback form; the email is null if the user left it out */
    val onSendFeedback: (message: String, email: String?, screenshot: Screenshot?) -> Unit = { _, _, _ -> },
    /** The user asked not to be told again which files Import tab reads */
    val onDismissImportTabFormats: () -> Unit = {},
    /** The user tapped Try again on the storage full warning */
    val onStorageFullTryAgain: () -> Unit = {},
    /** The snackbar finished showing [HomeUiState.userMessage] */
    val onUserMessageShown: () -> Unit = {},
    /** The user tapped the message's button */
    val onUserMessageAction: (UserMessage.Action) -> Unit = {},
    /** The user settled on a page, or the screen opened on it */
    val onPageViewed: (HomePage) -> Unit = {},
)

/** Where the home screen can go */
class HomeNavigation(
    /** The results of a search */
    val toSearch: (SearchDefinition) -> Unit = {},
    /** A tab, with where it was opened from */
    val toTab: (tabId: String, source: TabSource) -> Unit = { _, _ -> },
    /** A tab in a playlist, by its entry */
    val toPlaylistEntry: (entryId: Int, source: TabSource?) -> Unit = { _, _ -> },
    /** A playlist */
    val toPlaylist: (playlistId: Int) -> Unit = {},
    /** A saved search */
    val toSavedSearch: (id: Int) -> Unit = {},
    /** The editor for a new tab, filled from the file at [importUri] if there is one */
    val toCreateTab: (importUri: String?) -> Unit = {},
    /** The account screen */
    val toAccount: () -> Unit = {},
    /** The tuner */
    val toTuner: () -> Unit = {},
    /** The advanced settings */
    val toAdvancedSettings: () -> Unit = {},
    /** The list of what moderators answered about the user's tabs and fixes */
    val toReviewResponses: () -> Unit = {},
    /** The list of unfinished tabs */
    val toDrafts: () -> Unit = {},
)

/** The home screen: Favorites, Popular and the playlists, with search and the main menu */
@Composable
fun HomeScreen(
    state: HomeUiState,
    searchBar: TabsSearchBarState,
    actions: HomeActions,
    selectionActions: SongSelectionActions,
    navigation: HomeNavigation,
) {
    // kept when the layout changes with the window
    var currentPage by rememberSaveable { mutableStateOf(HomePage.Favorites) }
    var showMenu by rememberSaveable { mutableStateOf(false) }
    var showPlaylistsDialog by rememberSaveable { mutableStateOf(false) }
    var showTagsDialog by rememberSaveable { mutableStateOf(false) }
    var showRemoveSongsDialog by rememberSaveable { mutableStateOf(false) }
    val windowSize = currentWindowSize()
    // the tuner listens to the instrument, so it's hidden without a microphone
    val context = LocalContext.current
    val hasMicrophone = remember(context) { context.hasMicrophone() }
    val onNavigateToTuner = navigation.toTuner.takeIf { hasMicrophone }

    HomeMenu(
        visible = showMenu,
        onDismiss = { showMenu = false },
        state = state,
        actions = actions,
        navigation = navigation,
        onNavigateToTuner = onNavigateToTuner,
    )

    if (showPlaylistsDialog) {
        SongSelectionPlaylistsDialog(state.selection, selectionActions, onDismiss = { showPlaylistsDialog = false })
    }

    if (showTagsDialog) SongSelectionTagsDialog(state.selection, selectionActions, onDismiss = { showTagsDialog = false })

    if (showRemoveSongsDialog) {
        SongSelectionRemoveDialog(
            title = stringResource(R.string.favorites_remove_confirm_title),
            selection = state.selection,
            actions = selectionActions,
            onDismiss = { showRemoveSongsDialog = false },
        )
    }

    val find = rememberFindFieldState(actions.favoritesFilter)
    var filteringPlaylists by rememberSaveable { mutableStateOf(false) }
    val playlistsFilter = SongFilterActions(
        onOpen = { filteringPlaylists = true },
        onClose = {
            filteringPlaylists = false
            actions.onSearchPlaylists("")
        },
        onTextChange = actions.onSearchPlaylists,
    )
    val playlistsFind = rememberFindFieldState(playlistsFilter)
    // the field's text outlives the app being closed in the background, but the ViewModel's query doesn't
    LaunchedEffect(Unit) {
        if (filteringPlaylists && playlistsFind.value.text != state.playlistQuery) actions.onSearchPlaylists(playlistsFind.value.text)
    }
    val favoritesFilter = state.favorites.filter.takeIf { currentPage == HomePage.Favorites }
    // the search bar and the picked songs close first
    BackHandler(enabled = favoritesFilter != null && !searchBar.expanded && !state.selection.isSelecting, onBack = actions.favoritesFilter.onClose)
    BackHandler(enabled = filteringPlaylists && currentPage == HomePage.Playlists && !searchBar.expanded, onBack = playlistsFilter.onClose)

    val searchBarContent: @Composable ColumnScope.() -> Unit = {
        HomeSearchBar(
            state = state,
            searchBar = searchBar,
            selectionActions = selectionActions,
            navigation = navigation,
            onStorageFullTryAgain = actions.onStorageFullTryAgain,
            onOpenMenu = { showMenu = true },
            onPlaylistsClick = { showPlaylistsDialog = true },
            onTagsClick = { showTagsDialog = true },
            onRemoveSongsClick = { showRemoveSongsDialog = true },
            shownSongs = when (currentPage) {
                HomePage.Favorites -> state.favorites.songs
                HomePage.Popular -> state.popular.songs
                HomePage.Playlists -> emptyList()
            },
        )
    }
    val sortByDropdown: @Composable (HomePage) -> Unit = { page -> 
        when (page) {
            HomePage.Favorites -> Column {
                SongListHeader(state.favorites, find, stringResource(R.string.favorites_find_hint), actions.onSortFavorites, actions.favoritesFilter)
                state.favorites.filter?.takeIf { LocalIsTv.current }?.let { SongFilterRow(it, find, place = "favorites", onToggle = actions.favoritesFilter.onToggle) }
            }
            HomePage.Popular -> SortByDropdown(state.popular.sortBy, state.popular.sortOptions, { it.label() }, actions.onSortPopular)
            HomePage.Playlists -> FilterHeader(
                isOpen = filteringPlaylists,
                canFilter = state.playlistCount > 0 || state.savedSearchCount > 1,
                find = playlistsFind,
                hint = stringResource(R.string.playlist_search_label),
                onClose = playlistsFilter.onClose,
            ) { SortByDropdown(state.playlistsSortBy, PlaylistsSortBy.entries, { it.label() }, actions.onSortPlaylists) }
        }
    }
    val pageContent: @Composable (HomePage) -> Unit = { page -> HomePageContent(page, state, find, actions, selectionActions, navigation) }

    // on a TV the row is under the sort, where the remote gets to it
    // the open search bar has a row of its own
    val filterRow = favoritesFilter.takeUnless { LocalIsTv.current || searchBar.expanded }
    Column(modifier = Modifier.fillMaxSize()) {
        Box(
            modifier = Modifier
                .weight(1f)
                // the row ends above the keyboard, so the list above it doesn't leave room for it too
                .then(if (filterRow == null) Modifier else Modifier.consumeWindowInsets(WindowInsets.safeDrawing.only(WindowInsetsSides.Bottom)))
        ) {
            if (windowSize.isLarge) {
                HomeTabletLayout(
                    currentPage = currentPage,
                    onPageSelected = { currentPage = it },
                    onPageViewed = actions.onPageViewed,
                    onNavigateToTuner = onNavigateToTuner,
                    onOpenMenu = { showMenu = true },
                    hasNewResponse = state.newResponses.isNotEmpty(),
                    searchBar = searchBarContent,
                    sortByDropdown = sortByDropdown,
                    pageContent = pageContent,
                )
            } else {
                HomePhoneLayout(
                    windowSize = windowSize,
                    initialPage = currentPage,
                    onPageSettled = { page ->
                        currentPage = page
                        actions.onPageViewed(page)
                    },
                    searchBar = searchBarContent,
                    sortByDropdown = sortByDropdown,
                    pageContent = pageContent,
                )
            }
        }
        if (filterRow != null) SongFilterRow(filterRow, find, place = "favorites", onToggle = actions.favoritesFilter.onToggle)
    }

    // drawn last so it's on top of the content
    UserMessageSnackbarHost(
        message = state.userMessage,
        onMessageShown = actions.onUserMessageShown,
        onAction = actions.onUserMessageAction,
    )
}

/**
 * The menu's [icon], with a dot if moderators answered about the user's tabs or fixes and the user hasn't seen it: [inset] in from
 * the icon's top right corner, for an icon with empty space around what it draws
 */
@Composable
private fun MenuIconWithDot(hasNewResponse: Boolean, inset: Dp = 0.dp, icon: @Composable () -> Unit) {
    val description = stringResource(R.string.label_new_review_response)
    Box {
        icon()
        if (hasNewResponse) {
            // not a BadgedBox, which puts it outside the icon, where the menu's round button cuts it off
            Badge(modifier = Modifier.align(Alignment.TopEnd).padding(top = inset, end = inset).size(DOT_SIZE).semantics { contentDescription = description })
        }
    }
}

/** The size of the dot on the menu's icon */
private val DOT_SIZE = 10.dp

/**
 * The search bar (covered by the bar of what to do with the picked songs while any are picked from Favorites or
 * Popular), with the storage warning under it, emitted into the column it's called from
 */
@Composable
private fun ColumnScope.HomeSearchBar(
    state: HomeUiState,
    searchBar: TabsSearchBarState,
    selectionActions: SongSelectionActions,
    navigation: HomeNavigation,
    onStorageFullTryAgain: () -> Unit,
    onOpenMenu: () -> Unit,
    onPlaylistsClick: () -> Unit,
    onTagsClick: () -> Unit,
    onRemoveSongsClick: () -> Unit,
    /** The songs of the page that's showing, which can be selected together */
    shownSongs: List<PlaylistTab>,
) {
    Box {
        TabsSearchBar(
            modifier = Modifier
                .fillMaxWidth(),
            leadingIcon = {
                IconButton(onClick = onOpenMenu) {
                    // only during an import or export, or a screen reader would always read out its progress
                    if (state.importProgress > 0f) {
                        CircularProgressIndicator(progress = { state.importProgress })
                    }
                    MenuIconWithDot(hasNewResponse = state.newResponses.isNotEmpty(), inset = 6.dp) {
                        Icon(
                            imageVector = ImageVector.vectorResource(id = R.drawable.ic_launcher_foreground),
                            contentDescription = stringResource(R.string.generic_action_menu),
                            tint = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            },
            state = searchBar,
            onSearch = navigation.toSearch,
            onNavigateToTab = { navigation.toTab(it, TabSource.SEARCH) },
            onNavigateToPlaylistEntry = { navigation.toPlaylistEntry(it, TabSource.SEARCH) }
        )

        if (state.selection.isSelecting) {
            SongSelectionTopBar(
                selection = state.selection,
                songs = shownSongs,
                actions = selectionActions,
                onPlaylistsClick = onPlaylistsClick,
                onTagsClick = onTagsClick,
                onRemoveClick = onRemoveSongsClick,
                removeLabel = stringResource(R.string.action_remove_from_favorites),
                windowInsets = WindowInsets(0),
                modifier = Modifier
                    .matchParentSize()
                    .zIndex(2f),  // the search bar draws itself above its siblings
            )
        }
    }
    if (state.storageFull) {
        StorageFullBanner(
            onTryAgain = onStorageFullTryAgain,
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
        )
    }
}

/** A page's list */
@Composable
private fun HomePageContent(
    page: HomePage,
    state: HomeUiState,
    find: FindFieldState,
    actions: HomeActions,
    selectionActions: SongSelectionActions,
    navigation: HomeNavigation,
) {
    when (page) {
        // where the tabs the user writes are saved
        HomePage.Favorites -> SongListView(
            songs = state.favorites.songs,
            isLoading = state.favorites.isLoading,
            lastPlayed = state.favorites.lastPlayed,
            timesPlayed = state.favorites.timesPlayed,
            emptyListText = stringResource(if (state.favorites.isEmpty) R.string.empty_favorites else R.string.favorites_filter_no_results),
            header = state.favorites.filter?.takeIf { it.isFiltering }?.let { filter ->
                {
                    SongFilterSummary(
                        filter = filter,
                        countText = pluralStringResource(R.plurals.favorites_filter_count, filter.totalCount, filter.shownCount, filter.totalCount),
                        onToggle = actions.favoritesFilter.onToggle,
                        onClear = find.onClear,
                    )
                }
            },
            footer = state.favorites.filter?.moreInPlaylist?.let { more -> { MoreInPlaylist(more, onOpenPlaylist = navigation.toPlaylist) } },
            onNavigateToTab = { navigation.toTab(it, TabSource.FAVORITES) },
            selectedEntryIds = state.selection.selectedEntryIds,
            onToggleSelected = selectionActions.onToggleSong,
            newResponseTabIds = state.newResponseTabIds,
            tagsOfTabs = state.tagsOfTabs,
        )

        HomePage.Popular -> SongListView(
            songs = state.popular.songs,
            isLoading = state.popular.isLoading,
            emptyListText = stringResource(R.string.empty_popular),
            footer = state.popular.more?.let { more -> { MoreSongs(more, onLoadMore = actions.onLoadMorePopular) } },
            onNearEnd = actions.onLoadMorePopular.takeIf { state.popular.more?.let { it.loadsAtEnd && it.loadingState is LoadingState.NotStarted } == true },
            onNavigateToTab = { navigation.toTab(it, TabSource.POPULAR) },
            selectedEntryIds = state.selection.selectedEntryIds,
            onToggleSelected = selectionActions.onToggleSong,
            newResponseTabIds = state.newResponseTabIds,
            tagsOfTabs = state.tagsOfTabs,
        )

        HomePage.Playlists -> PlaylistListView(
            items = state.playlistItems,
            sharedSyncIds = state.sharedPlaylistSyncIds,
            sharedWithPeopleSyncIds = state.playlistsSharedWithPeople,
            playlistCount = state.playlistCount,
            savedSearchCount = state.savedSearchCount,
            onCreatePlaylist = actions.onCreatePlaylist,
            onNavigateToPlaylist = navigation.toPlaylist,
            onNavigateToSavedSearch = navigation.toSavedSearch,
        )
    }
}

/** The left and right parts of the safe drawing insets */
@Composable
private fun horizontalSafeDrawingInsets() = WindowInsets(
    left = WindowInsets.safeDrawing.getLeft(LocalDensity.current, LocalLayoutDirection.current),
    right = WindowInsets.safeDrawing.getRight(LocalDensity.current, LocalLayoutDirection.current)
)

/**
 * Home on a tablet: a navigation rail beside the page, with search at the top of it. [onNavigateToTuner] is null
 * to hide the tuner.
 */
@Composable
private fun HomeTabletLayout(
    currentPage: HomePage,
    onPageSelected: (HomePage) -> Unit,
    onPageViewed: (HomePage) -> Unit,
    onNavigateToTuner: (() -> Unit)?,
    onOpenMenu: () -> Unit,
    /** Whether the menu has an answer from moderators that the user hasn't seen */
    hasNewResponse: Boolean,
    searchBar: @Composable ColumnScope.() -> Unit,
    sortByDropdown: @Composable (HomePage) -> Unit,
    pageContent: @Composable (HomePage) -> Unit,
) {
    Row(modifier = Modifier.windowInsetsPadding(horizontalSafeDrawingInsets())) {
        HomeNavigationRail(
            currentPage = currentPage,
            onPageSelected = onPageSelected,
            onNavigateToTuner = onNavigateToTuner,
            onOpenSettings = onOpenMenu,
            hasNewResponse = hasNewResponse,
        )
        Column(
            modifier = Modifier
                .weight(1f)
                .windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Top))
        ) {
            searchBar()
            Box(modifier = Modifier.padding(start = 8.dp, end = 8.dp, top = 8.dp)) {
                sortByDropdown(currentPage)
            }
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(horizontal = 8.dp)
            ) {
                pageContent(currentPage)
            }
        }
    }

    LaunchedEffect(currentPage) {
        onPageViewed(currentPage)
    }
}

/**
 * Lays out the two children of [content], the second below the first, or [beside] it [spacing] apart, in the space
 * the first leaves. Unlike a Row or a Column, the children keep their place in the composition either way.
 */
@Composable
private fun AboveOrBeside(beside: Boolean, spacing: Dp, modifier: Modifier = Modifier, content: @Composable () -> Unit) {
    Layout(content = content, modifier = modifier) { measurables, constraints ->
        val gap = spacing.roundToPx()
        val loose = constraints.copy(minWidth = 0, minHeight = 0)
        val first = measurables[0].measure(loose)
        val second = measurables.getOrNull(1)?.measure(
            if (beside) {
                loose.copy(maxWidth = (constraints.maxWidth - first.width - gap).coerceAtLeast(0))
            } else {
                loose.copy(maxHeight = (constraints.maxHeight - first.height).coerceAtLeast(0))
            }
        )
        val width = if (beside) first.width + gap + (second?.width ?: 0) else maxOf(first.width, second?.width ?: 0)
        val height = if (beside) maxOf(first.height, second?.height ?: 0) else first.height + (second?.height ?: 0)
        layout(width.coerceIn(constraints.minWidth, constraints.maxWidth), height.coerceIn(constraints.minHeight, constraints.maxHeight)) {
            first.placeRelative(0, 0)
            if (beside) second?.placeRelative(first.width + gap, 0) else second?.placeRelative(0, first.height)
        }
    }
}

/**
 * Home on a phone: tabs above pages the user can swipe between. In landscape the search bar, tabs
 * and sort are beside the list instead of above it.
 */
@Composable
private fun HomePhoneLayout(
    windowSize: WindowSize,
    initialPage: HomePage,
    onPageSettled: (HomePage) -> Unit,
    searchBar: @Composable ColumnScope.() -> Unit,
    sortByDropdown: @Composable (HomePage) -> Unit,
    pageContent: @Composable (HomePage) -> Unit,
) {
    val pages = HomePage.entries
    // not saved here: [initialPage] is, and an older page saved before the tablet layout was shown would win over it
    val pagerState = remember { PagerState(currentPage = initialPage.ordinal) { pages.size } }
    // the Sort By dropdowns are in a pager of their own, which scrolls with the lists'
    val sortPagerState = remember { PagerState(currentPage = initialPage.ordinal) { pages.size } }
    val scrollingFollowingPair by remember {
        derivedStateOf {
            if (pagerState.isScrollInProgress) {
                pagerState to sortPagerState
            } else if (sortPagerState.isScrollInProgress) {
                sortPagerState to pagerState
            } else null
        }
    }
    val scope = rememberCoroutineScope()

    val content = @Composable {
        Column(modifier = if (windowSize.isShortAndWide) Modifier.fillMaxWidth(0.4f) else Modifier) {
            searchBar()
            PrimaryTabRow(
                selectedTabIndex = pagerState.currentPage,
                containerColor = Color.Unspecified
            ) {
                pages.forEach { page ->
                    val selected = pagerState.currentPage == page.ordinal
                    val item = page.navigationItem()
                    Tab(
                        icon = { Icon(imageVector = if (selected) item.activeIcon else item.inactiveIcon, contentDescription = null) },
                        // with large text a name can be wider than its tab, and would break in the middle of the word
                        text = { Text(item.title, autoSize = TabNameSize, maxLines = 1, softWrap = false) },
                        selected = selected,
                        onClick = { scope.launch { pagerState.animateScrollToPage(page.ordinal) } }
                    )
                }
            }

            HorizontalPager(
                state = sortPagerState,
                verticalAlignment = Alignment.Top,
                beyondViewportPageCount = pages.size,
                contentPadding = PaddingValues(start = 8.dp, end = 8.dp, top = 8.dp),
                pageSpacing = 8.dp,
            ) { page ->
                UnlessHiddenFromKeyboard(sortPagerState, page) { sortByDropdown(pages[page]) }
            }
        }

        HorizontalPager(
            state = pagerState,
            verticalAlignment = Alignment.Top,
            beyondViewportPageCount = pages.size,
            contentPadding = PaddingValues(horizontal = 8.dp),
            pageSpacing = 8.dp,
            modifier = Modifier
                .fillMaxHeight()
        ) { page ->
            UnlessHiddenFromKeyboard(pagerState, page) { pageContent(pages[page]) }
        }
    }

    // one layout for both, rather than a Row or a Column, so what the pages remember and save (a
    // dialog, the text typed in it, how far a list is scrolled) is kept when the phone is rotated
    AboveOrBeside(
        beside = windowSize.isShortAndWide,
        spacing = 4.dp,
        modifier = if (windowSize.isShortAndWide) {
            Modifier.windowInsetsPadding(horizontalSafeDrawingInsets())
        } else {
            Modifier
                .windowInsetsPadding(horizontalSafeDrawingInsets())
                .windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Top))
        },
        content = content,
    )

    LaunchedEffect(pagerState) {
        snapshotFlow { pagerState.settledPage }.collect { onPageSettled(pages[it]) }
    }

    LaunchedEffect(scrollingFollowingPair) {
        val (scrollingState, followingState) = scrollingFollowingPair ?: return@LaunchedEffect
        snapshotFlow { Pair(scrollingState.currentPage, scrollingState.currentPageOffsetFraction) }
            .collect { (currentPage, currentPageOffsetFraction) ->
                followingState.scrollToPage(
                    page = currentPage,
                    pageOffsetFraction = currentPageOffsetFraction
                )
            }
    }
}

/**
 * [page] of the pager, left out while it's off the screen and a keyboard or remote moves the focus: Tab would move it
 * there and scroll the pager. Its saved state is kept.
 */
@Composable
private fun UnlessHiddenFromKeyboard(pagerState: PagerState, page: Int, content: @Composable () -> Unit) {
    val usingKeys = LocalInputModeManager.current.inputMode == InputMode.Keyboard
    val shown by remember(pagerState, page) { derivedStateOf { pagerState.currentPage == page || pagerState.isScrollInProgress } }
    val savedState = rememberSaveableStateHolder()
    if (shown || !usingKeys) savedState.SaveableStateProvider(page, content)
}

/** How a page's tab or navigation rail item shows it */
private class HomeNavigationItem(val title: String, val inactiveIcon: ImageVector, val activeIcon: ImageVector)

/** This page's title and icons */
@Composable
private fun HomePage.navigationItem() = when (this) {
    HomePage.Favorites -> HomeNavigationItem(stringResource(id = R.string.title_favorites_playlist), Icons.Default.FavoriteBorder, Icons.Filled.Favorite)
    HomePage.Popular -> HomeNavigationItem(stringResource(id = R.string.title_popular_playlist), Icons.Outlined.Person, Icons.Filled.Person)
    HomePage.Playlists -> HomeNavigationItem(
        stringResource(id = R.string.title_playlists_page),
        ImageVector.vectorResource(R.drawable.ic_playlist_play_light),
        ImageVector.vectorResource(R.drawable.ic_playlist_play)
    )
}

/** The home screen's navigation on a tablet: its pages, then the tuner and the menu with the settings */
@Composable
private fun HomeNavigationRail(
    currentPage: HomePage,
    onPageSelected: (HomePage) -> Unit,
    onNavigateToTuner: (() -> Unit)?,
    onOpenSettings: () -> Unit,
    /** Whether the menu has an answer from moderators that the user hasn't seen */
    hasNewResponse: Boolean,
) {
    NavigationRail(
        containerColor = Color.Unspecified,
        windowInsets = WindowInsets.safeDrawing.only(WindowInsetsSides.Vertical),
    ) {
        Spacer(Modifier.height(8.dp))
        HomePage.entries.forEach { page ->
            val selected = currentPage == page
            val item = page.navigationItem()
            NavigationRailItem(
                selected = selected,
                onClick = { onPageSelected(page) },
                icon = { Icon(if (selected) item.activeIcon else item.inactiveIcon, contentDescription = null) },
                label = { Text(item.title) },
            )
        }
        Spacer(Modifier.weight(1f))
        if (onNavigateToTuner != null) {
            NavigationRailItem(
                selected = false,
                onClick = onNavigateToTuner,
                icon = { Icon(Icons.Default.GraphicEq, contentDescription = null) },
                label = { Text(stringResource(id = R.string.tuner_title)) },
            )
        }
        NavigationRailItem(
            selected = false,
            onClick = onOpenSettings,
            icon = { MenuIconWithDot(hasNewResponse) { Icon(Icons.Outlined.Settings, contentDescription = null) } },
            label = { Text(stringResource(id = R.string.menu_section_settings)) },
        )
    }
}

/** Preview of [HomeScreen] on a phone and tablet, and a phone in landscape */
@Preview(
    name = "Phone, landscape",
    device = "spec:width=411dp,height=891dp,dpi=420,isRound=false,chinSize=0dp,orientation=landscape"
)
@PhoneAndTabletPreviews
@Composable
private fun HomeScreenPreview() {
    AppTheme {
        HomeScreen(
            state = HomeUiState(importProgress = 0.6f),
            searchBar = TabsSearchBarState(query = ""),
            actions = HomeActions(),
            selectionActions = SongSelectionActions(),
            navigation = HomeNavigation(),
        )
    }
}
