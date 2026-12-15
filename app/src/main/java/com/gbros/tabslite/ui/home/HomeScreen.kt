package com.gbros.tabslite.ui.home

import android.app.Activity.RESULT_OK
import android.content.Intent
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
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
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.FavoriteBorder
import androidx.compose.material.icons.filled.GraphicEq
import androidx.compose.material.icons.filled.Person
import androidx.compose.material.icons.outlined.Person
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FloatingActionButton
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
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.res.vectorResource
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation.NavController
import androidx.navigation.NavGraphBuilder
import androidx.navigation.compose.composable
import com.gbros.tabslite.platform.EditionServices
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.flow.first
import kotlinx.serialization.Serializable
import com.gbros.tabslite.utilities.Screenshot
import com.gbros.tabslite.appContainer
import com.gbros.tabslite.isStorageFull
import com.gbros.tabslite.restartApp
import com.gbros.tabslite.LoadingState
import com.gbros.tabslite.R
import com.gbros.tabslite.data.FontStyle
import com.gbros.tabslite.data.AutoscrollMode
import com.gbros.tabslite.data.ThemeSelection
import com.gbros.tabslite.data.playlist.Playlist
import com.gbros.tabslite.data.playlist.PlaylistTab
import com.gbros.tabslite.data.playlist.TabSuggestion
import com.gbros.tabslite.ui.theme.AppTheme

import com.gbros.tabslite.ui.common.FeedbackSheet
import com.gbros.tabslite.ui.common.PhoneAndTabletPreviews
import com.gbros.tabslite.ui.common.LIST_PANE_WIDTH
import com.gbros.tabslite.ui.common.TabListDetail
import com.gbros.tabslite.ui.common.TabPane
import com.gbros.tabslite.ui.common.TabTarget
import com.gbros.tabslite.ui.common.PlaylistsSortBy
import com.gbros.tabslite.ui.common.SongListView
import com.gbros.tabslite.ui.common.SongSelectionTopBar
import androidx.compose.ui.zIndex
import com.gbros.tabslite.ui.common.SortBy
import com.gbros.tabslite.ui.common.SortByDropdown
import com.gbros.tabslite.ui.search.SearchSuggestionsUiState
import com.gbros.tabslite.ui.search.TabsSearchBar
import com.gbros.tabslite.ui.common.UserMessage
import com.gbros.tabslite.ui.common.currentWindowSize
import com.gbros.tabslite.ui.common.UserMessageSnackbarHost
import com.gbros.tabslite.ui.common.supportEmailUri
import com.gbros.tabslite.utilities.UsageMetrics.TabSource
import com.gbros.tabslite.utilities.openWebPage
import com.gbros.tabslite.utilities.tryOpenUri

/**
 * The home screen, where the app starts
 */
@Serializable
data object HomeRoute

/** The width of a Material navigation rail, which Home shows on tablet-sized windows */
private val NAVIGATION_RAIL_WIDTH = 80.dp

fun NavController.popUpToHome() {
    if (!popBackStack(route = HomeRoute, inclusive = false)) {
        // fallback if home wasn't on the back stack
        navigate(HomeRoute)
    }
}

fun NavGraphBuilder.homeScreen(
    onNavigateToSearch: (String) -> Unit,
    onNavigateToTab: (String, TabSource) -> Unit,
    onNavigateToPlaylist: (Int) -> Unit,
    onNavigateToPlaylistEntry: (Int, TabSource?) -> Unit,
    onNavigateToCreateTab: (importUri: String?) -> Unit,
    onNavigateToAccount: () -> Unit,
    onNavigateToTuner: () -> Unit,
    onNavigateToAdvancedSettings: () -> Unit,
    /** Shows a tab beside the lists on a wide window */
    tabPane: TabPane? = null,
) {
    composable<HomeRoute> {
        val context = LocalContext.current
        val app = context.appContainer
        val viewModel = viewModel {
            // the application, not this activity, which the ViewModel outlives when it's recreated
            val appContext = context.applicationContext
            val storage = object : StorageStatus {
                override val startedFull = app.storageFull
                override fun isFull() = isStorageFull(appContext)
                override fun restartApp() = restartApp(appContext)
            }
            HomeViewModel(app.tabs, app.playlists, app.account, app.settings, app.nowPlaying, storage = storage, feedback = app.feedback, documents = app.documents)
        }
        val state by viewModel.state.collectAsStateWithLifecycle()
        LaunchedEffect(viewModel) {
            // the first state after the placeholder is the saved data: the app's start is done
            viewModel.state.drop(1).first()
            EditionServices.reportFullyDisplayed()
        }
        // what the search field shows is kept here, so typing never waits on the ViewModel
        var searchBarQuery by remember { mutableStateOf(viewModel.tabSearchBarViewModel.query) }
        // the list pane beside a tab has room for the navigation rail too
        TabListDetail(tabPane, listWidth = LIST_PANE_WIDTH + NAVIGATION_RAIL_WIDTH) { openTab ->
            HomeScreen(
                state = state,
                onFavoriteSongListSortByChange = viewModel::sortFavorites,
                onPopularSongListSortByChange = viewModel::sortPopular,
                onPlaylistsSortByChange = viewModel::sortPlaylists,
                onSearchPlaylists = viewModel::searchPlaylists,
                searchBarQuery = searchBarQuery,
                searchBarSuggestions = viewModel.tabSearchBarViewModel.suggestions.collectAsStateWithLifecycle().value,
                onTabSearchBarQueryChange = { searchBarQuery = it; viewModel.tabSearchBarViewModel.onQueryChange(it) },
                onTurnOnNowPlaying = viewModel.tabSearchBarViewModel::onTurnOnNowPlaying,
                onDismissNowPlayingBanner = viewModel.tabSearchBarViewModel::onDismissNowPlayingBanner,
                onNavigateToSearch = onNavigateToSearch,
                onExportPlaylists = viewModel::exportPlaylists,
                onImportPlaylists = viewModel::importPlaylists,
                onUserMessageShown = viewModel::onUserMessageShown,
                onSendFeedback = viewModel::sendFeedback,
                onStorageFullTryAgain = viewModel::onStorageFullTryAgain,
                onCreatePlaylist = viewModel::createPlaylist,
                onToggleSongSelected = viewModel::toggleSongSelected,
                onClearSongSelection = viewModel::clearSongSelection,
                onChooseSelectionTargetPlaylist = viewModel::chooseSelectionTargetPlaylist,
                onCreateSelectionTargetPlaylist = viewModel::createSelectionTargetPlaylist,
                onAddSelectedSongsToPlaylist = viewModel::addSelectedSongsToPlaylist,
                onThemeSelectionChange = viewModel::setAppTheme,
                onFontStyleSelectionChange = viewModel::setTextStyle,
                onAutoscrollModeSelectionChange = viewModel::setAutoscrollMode,
                navigateToPlaylistById = onNavigateToPlaylist,
                navigateToTabByTabId = { id, source -> openTab(TabTarget.Tab(id, source)) { onNavigateToTab(id, source) } },
                navigateToPlaylistEntryById = { id, source -> openTab(TabTarget.PlaylistEntry(id, source)) { onNavigateToPlaylistEntry(id, source) } },
                onNavigateToCreateTab = onNavigateToCreateTab,
                onNavigateToAccount = onNavigateToAccount,
                onNavigateToTuner = onNavigateToTuner,
                onNavigateToAdvancedSettings = onNavigateToAdvancedSettings,
                onPageViewed = viewModel::onPageViewed,
                onDismissImportTabFormats = viewModel::dismissImportTabFormats,
            )
        }
    }
}

@Composable
fun HomeScreen(
    state: HomeUiState,
    onFavoriteSongListSortByChange: (SortBy) -> Unit,
    onPopularSongListSortByChange: (SortBy) -> Unit,
    onPlaylistsSortByChange: (PlaylistsSortBy) -> Unit,
    onSearchPlaylists: (query: String) -> Unit = {},
    searchBarQuery: String,
    searchBarSuggestions: SearchSuggestionsUiState,
    onTabSearchBarQueryChange: (query: String) -> Unit,
    onTurnOnNowPlaying: () -> Unit,
    onDismissNowPlayingBanner: () -> Unit,
    onNavigateToSearch: (query: String) -> Unit,
    onExportPlaylists: (destinationFile: String) -> Unit,
    onImportPlaylists: (sourceFile: String) -> Unit,
    onUserMessageShown: () -> Unit,
    onStorageFullTryAgain: () -> Unit,
    onCreatePlaylist: (title: String, description: String) -> Unit,
    onToggleSongSelected: (entryId: Int) -> Unit,
    onClearSongSelection: () -> Unit,
    onChooseSelectionTargetPlaylist: (Playlist) -> Unit,
    onCreateSelectionTargetPlaylist: (title: String, description: String) -> Unit,
    onAddSelectedSongsToPlaylist: () -> Unit,
    onThemeSelectionChange: (ThemeSelection) -> Unit,
    onFontStyleSelectionChange: (FontStyle) -> Unit,
    onAutoscrollModeSelectionChange: (AutoscrollMode) -> Unit,
    navigateToTabByTabId: (id: String, source: TabSource) -> Unit,
    navigateToPlaylistById: (id: Int) -> Unit,
    navigateToPlaylistEntryById: (id: Int, source: TabSource?) -> Unit,
    onNavigateToCreateTab: (importUri: String?) -> Unit,
    onNavigateToAccount: () -> Unit,
    onNavigateToTuner: () -> Unit,
    onNavigateToAdvancedSettings: () -> Unit,
    onSendFeedback: (message: String, email: String?, screenshot: Screenshot?) -> Unit = { _, _, _ -> },
    /**
     * The user settled on a page (0 Favorites, 1 Popular, 2 Playlists), or the screen opened on it
     */
    onPageViewed: (page: Int) -> Unit = {},
    /**
     * The user asked not to be told again which files Import tab reads
     */
    onDismissImportTabFormats: () -> Unit = {},
) {
    // the page shown (0 Favorites, 1 Popular, 2 Playlists), kept when the layout changes with the window
    var currentPage by rememberSaveable { mutableIntStateOf(0) }
    val windowSize = currentWindowSize()

    var showAboutDialog by remember { mutableStateOf(false) }
    var showFeedbackSheet by rememberSaveable { mutableStateOf(false) }

    // handle playlist data export
    val exportDataFilePickerActivityLauncher = rememberLauncherForActivityResult(contract = ActivityResultContracts.StartActivityForResult()) { result ->
        if (result.resultCode == RESULT_OK && result.data?.data != null) {
            onExportPlaylists(result.data!!.data!!.toString())
        } // else: user cancelled the action
    }

    // handle playlist data import
    val importPlaylistsPickerLauncher = rememberLauncherForActivityResult(contract = ActivityResultContracts.GetContent()) { fileToImport ->
        if (fileToImport != null) {
            onImportPlaylists(fileToImport.toString())
        } // else: user cancelled the action
    }

    // handle importing a tab file: the user picks its song next, then the file fills in the editor.
    // ChordPro files rarely have a MIME type the picker knows, so any file can be picked.
    val importTabPickerLauncher = rememberLauncherForActivityResult(contract = ActivityResultContracts.OpenDocument()) { fileToImport ->
        if (fileToImport != null) {
            onNavigateToCreateTab(fileToImport.toString())
        } // else: user cancelled the action
    }

    // before the file picker, Import tab says which files it reads, until the user asks not to be told again
    var showImportTabFormats by rememberSaveable { mutableStateOf(false) }
    if (showImportTabFormats) {
        ImportTabFormatsDialog(
            onContinue = {
                showImportTabFormats = false
                importTabPickerLauncher.launch(arrayOf("*/*"))
            },
            onDontShowAgain = {
                showImportTabFormats = false
                onDismissImportTabFormats()
                importTabPickerLauncher.launch(arrayOf("*/*"))
            },
            onDismiss = { showImportTabFormats = false },
        )
    }

    if (showAboutDialog) {
        // without accounts, tabs are created on the website, and feedback is an email
        val uriHandler = LocalUriHandler.current
        val context = LocalContext.current
        AboutDialog(
            selectedTheme = state.appTheme,
            selectedFontStyle = state.fontStyle,
            selectedAutoscrollMode = state.autoscrollMode,
            onDismissRequest = { showAboutDialog = false },
            onCreateTabClicked = {
                showAboutDialog = false
                val onWeb = state.createTabOnWebUrl
                if (onWeb == null) onNavigateToCreateTab(null) else context.openWebPage(onWeb)
            },
            onImportTabClicked = if (state.showImportTab) {
                {
                    showAboutDialog = false
                    if (state.showImportTabFormats) {
                        showImportTabFormats = true
                    } else {
                        importTabPickerLauncher.launch(arrayOf("*/*"))
                    }
                }
            } else null,
            onNavigateToAccount = if (state.showAccount) {
                {
                    showAboutDialog = false
                    onNavigateToAccount()
                }
            } else null,
            showLeaveReview = state.showLeaveReview,
            onExportPlaylistsClicked = {
                showAboutDialog = false

                // launch a file picker to find where to export the playlist data to
                val filePickerEvent = Intent(Intent.ACTION_CREATE_DOCUMENT).apply {
                    addCategory(Intent.CATEGORY_OPENABLE)
                    type = "application/json"
                    putExtra(Intent.EXTRA_TITLE, "tabslite_backup.json")
                }
                exportDataFilePickerActivityLauncher.launch(filePickerEvent)
            },
            onImportPlaylistsClicked = {
                showAboutDialog = false

                // launch a file picker to choose the file to import
                importPlaylistsPickerLauncher.launch("application/json")
            },
            onSwitchThemeMode = onThemeSelectionChange,
            onNavigateToTuner = {
                showAboutDialog = false
                onNavigateToTuner()
            },
            onSwitchFontStyle = onFontStyleSelectionChange,
            onSwitchAutoscrollMode = onAutoscrollModeSelectionChange,
            onNavigateToAdvancedSettings = {
                showAboutDialog = false
                onNavigateToAdvancedSettings()
            },
            onSendFeedbackClicked = {
                showAboutDialog = false
                if (!state.sendsFeedbackByEmail) {
                    showFeedbackSheet = true
                } else {
                    uriHandler.tryOpenUri(supportEmailUri(context, subject = "Tabs Lite feedback"))
                }
            }
        )
    }

    if (showFeedbackSheet) {
        FeedbackSheet(
            title = stringResource(R.string.feedback_title),
            onSend = { message, email, screenshot ->
                showFeedbackSheet = false
                onSendFeedback(message, email, screenshot)
            },
            onDismiss = { showFeedbackSheet = false }
        )
    }



    // the search bar, covered by the bar to add songs to a playlist while songs are picked from Favorites or Popular
    val searchBar = @Composable {
        Box {
            TabsSearchBar(
                modifier = Modifier
                    .fillMaxWidth(),
                leadingIcon = {
                    IconButton(onClick = { showAboutDialog = true }) {
                        Box(modifier = Modifier) {
                            CircularProgressIndicator(progress = { state.importProgress })
                        }
                        Icon(
                            imageVector = ImageVector.vectorResource(id = R.drawable.ic_launcher_foreground),
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                },
                query = searchBarQuery,
                suggestions = searchBarSuggestions,
                onSearch = onNavigateToSearch,
                onQueryChange = onTabSearchBarQueryChange,
                onTurnOnNowPlaying = onTurnOnNowPlaying,
                onDismissNowPlayingBanner = onDismissNowPlayingBanner,
                onNavigateToTabById = { navigateToTabByTabId(it, TabSource.SEARCH) },
                onNavigateToPlaylistEntryById = { navigateToPlaylistEntryById(it, TabSource.SEARCH) }
            )

            if (state.selection.isSelecting) {
                SongSelectionTopBar(
                    selection = state.selection,
                    onClear = onClearSongSelection,
                    onChooseTarget = onChooseSelectionTargetPlaylist,
                    onCreateTarget = onCreateSelectionTargetPlaylist,
                    onAddToPlaylist = onAddSelectedSongsToPlaylist,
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

    // each page's Sort By dropdown
    val sortByDropdown = @Composable { page: Int ->
        when (page) {
            0 -> SortByDropdown(
                selectedSort = state.favorites.sortBy,
                onOptionSelected = onFavoriteSongListSortByChange
            )
            1 -> SortByDropdown(
                selectedSort = state.popular.sortBy,
                onOptionSelected = onPopularSongListSortByChange
            )
            2 -> SortByDropdown(
                selectedSort = state.playlistsSortBy,
                onOptionSelected = onPlaylistsSortByChange
            )
        }
    }

    // without accounts, tabs are written on the website, from the menu
    val showCreateTab = state.createTabOnWebUrl == null && !state.selection.isSelecting
    val createTabButton = @Composable { modifier: Modifier ->
        FloatingActionButton(onClick = { onNavigateToCreateTab(null) }, modifier = modifier) {
            Icon(imageVector = Icons.Default.Edit, contentDescription = stringResource(id = R.string.title_create_tab))
        }
    }

    // each page's list
    val pageContent = @Composable { page: Int, showCreateTabButton: Boolean ->
        when (page) {
            // Favorites page, where tabs the user writes are saved, so it's where a new one starts
            0 -> Box(modifier = Modifier.fillMaxSize()) {
                SongListView(
                    songs = state.favorites.songs,
                    isLoading = state.favorites.isLoading,
                    emptyListText = stringResource(R.string.empty_favorites),
                    navigateToTabById = { navigateToTabByTabId(it, TabSource.FAVORITES) },
                    navigateToTabByPlaylistEntryId = { navigateToPlaylistEntryById(it, TabSource.FAVORITES) },
                    navigateByPlaylistEntryId = false,
                    selectedEntryIds = state.selection.selectedEntryIds,
                    onToggleSelected = onToggleSongSelected,
                )
                if (showCreateTabButton && showCreateTab) {
                    createTabButton(
                        Modifier
                            .padding(16.dp)
                            .align(Alignment.BottomEnd)
                            .navigationBarsPadding()
                    )
                }
            }

            // Popular page
            1 -> SongListView(
                songs = state.popular.songs,
                isLoading = state.popular.isLoading,
                emptyListText = stringResource(R.string.empty_popular),
                navigateToTabById = { navigateToTabByTabId(it, TabSource.POPULAR) },
                navigateToTabByPlaylistEntryId = { navigateToPlaylistEntryById(it, TabSource.POPULAR) },
                navigateByPlaylistEntryId = false,  // can't navigate by playlisty entry because the playlist entries get cleared and refreshed each time the activity starts (e.g. when device is rotated or dark mode is enabled)
                selectedEntryIds = state.selection.selectedEntryIds,
                onToggleSelected = onToggleSongSelected,
            )

            // Playlists page
            2 -> PlaylistListView(
                playlists = state.playlists,
                sharedSyncIds = state.sharedPlaylistSyncIds,
                sharedWithPeopleSyncIds = state.playlistsSharedWithPeople,
                playlistCount = state.playlistCount,
                query = state.playlistQuery,
                onQueryChange = onSearchPlaylists,
                onCreatePlaylist = onCreatePlaylist,
                navigateToPlaylistById = navigateToPlaylistById
            )
        }
    }

    val horizontalInsets = WindowInsets(
        left = WindowInsets.safeDrawing.getLeft(LocalDensity.current, LocalLayoutDirection.current),
        right = WindowInsets.safeDrawing.getRight(LocalDensity.current, LocalLayoutDirection.current)
    )

    if (windowSize.isLarge) {
        // tablets: a navigation rail beside the page, with search at the top of it
        Row(modifier = Modifier.windowInsetsPadding(horizontalInsets)) {
            HomeNavigationRail(
                currentPage = currentPage,
                onPageSelected = { currentPage = it },
                onNavigateToTuner = onNavigateToTuner,
                onOpenSettings = { showAboutDialog = true },
                header = if (showCreateTab) {
                    { createTabButton(Modifier) }
                } else null,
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
                    pageContent(currentPage, false)
                }
            }
        }

        LaunchedEffect(Unit) {
            snapshotFlow { currentPage }.collect { onPageViewed(it) }
        }
    } else {
        // phones: tabs above pages the user can swipe between
        val pagerState = rememberPagerState(initialPage = currentPage, pageCount = { 3 })
        val secondaryPagerState = rememberPagerState(initialPage = currentPage, pageCount = { 3 })
        val scrollingFollowingPair by remember {  // handle the sort by dropdown being in a separate pager
            derivedStateOf {
                if (pagerState.isScrollInProgress) {
                    pagerState to secondaryPagerState
                } else if (secondaryPagerState.isScrollInProgress) {
                    secondaryPagerState to pagerState
                } else null
            }
        }
        var pagerNav by remember { mutableIntStateOf(-1) }

        val content = @Composable {
            // a phone in landscape has the search bar, tabs and sort beside the list
            val columnModifier = if (windowSize.isShortAndWide) {
                Modifier
                    .fillMaxWidth(0.4f)
            } else {
                Modifier
            }

            Column(
                modifier = columnModifier
            ) {
                searchBar()
                PrimaryTabRow (
                    selectedTabIndex = pagerState.currentPage,
                    containerColor = Color.Unspecified
                ) {
                    homePages().forEachIndexed { index, page ->
                        TabRowItem(
                            selected = pagerState.currentPage == index,
                            inactiveIcon = page.inactiveIcon,
                            activeIcon = page.activeIcon,
                            title = page.title
                        ) {
                            pagerNav = if (pagerNav != index) index else -1
                        }
                    }
                }

                // Sort By dropdowns
                HorizontalPager(
                    state = secondaryPagerState,
                    verticalAlignment = Alignment.Top,
                    beyondViewportPageCount = 3,
                    contentPadding = PaddingValues(start = 8.dp, end = 8.dp, top = 8.dp),
                    pageSpacing = 8.dp,
                    modifier = Modifier
                ) { page ->
                    sortByDropdown(page)
                }
            }

            HorizontalPager(
                state = pagerState,
                verticalAlignment = Alignment.Top,
                beyondViewportPageCount = 3,
                contentPadding = PaddingValues(horizontal = 8.dp),
                pageSpacing = 8.dp,
                modifier = Modifier
                    .fillMaxHeight()
            ) { page ->
                pageContent(page, true)
            }
        }

        if (windowSize.isShortAndWide) {
            Row (
                modifier = Modifier.windowInsetsPadding(horizontalInsets),
                horizontalArrangement = Arrangement.spacedBy(4.dp),
                content = {
                    content()
                }
            )
        } else {
            Column(
                modifier = Modifier
                    .windowInsetsPadding(horizontalInsets)
                    .windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Top)),
                content = {
                    content()
                }
            )
        }

        LaunchedEffect(pagerState) {
            snapshotFlow { pagerState.settledPage }.collect {
                currentPage = it
                onPageViewed(it)
            }
        }

        // scroll to page when that page's tab is clicked
        LaunchedEffect(pagerNav) {
            if (pagerNav >= 0 && pagerNav != pagerState.currentPage) {
                pagerState.animateScrollToPage(pagerNav)
            }
            pagerNav = -1
        }

        // sync secondary horizontal pager for sort by dropdown to primary (and vice versa)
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

    // result of a playlist import or export; drawn last so it's on top of the content
    UserMessageSnackbarHost(
        message = state.userMessage,
        onMessageShown = onUserMessageShown
    )
}

/**
 * One of the home screen's pages, as its tab or navigation rail item shows it
 */
private data class HomePage(val title: String, val inactiveIcon: ImageVector, val activeIcon: ImageVector)

@Composable
private fun homePages() = listOf(
    HomePage(stringResource(id = R.string.title_favorites_playlist), Icons.Default.FavoriteBorder, Icons.Filled.Favorite),
    HomePage(stringResource(id = R.string.title_popular_playlist), Icons.Outlined.Person, Icons.Filled.Person),
    HomePage(
        stringResource(id = R.string.title_playlists_page),
        ImageVector.vectorResource(R.drawable.ic_playlist_play_light),
        ImageVector.vectorResource(R.drawable.ic_playlist_play)
    ),
)

/**
 * The home screen's navigation on a tablet: its pages, then the tuner and the menu with the settings
 */
@Composable
private fun HomeNavigationRail(
    currentPage: Int,
    onPageSelected: (Int) -> Unit,
    onNavigateToTuner: () -> Unit,
    onOpenSettings: () -> Unit,
    header: (@Composable ColumnScope.() -> Unit)?,
) {
    NavigationRail(
        header = header,
        containerColor = Color.Unspecified,
        windowInsets = WindowInsets.safeDrawing.only(WindowInsetsSides.Vertical),
    ) {
        Spacer(Modifier.height(8.dp))
        homePages().forEachIndexed { index, page ->
            val selected = currentPage == index
            NavigationRailItem(
                selected = selected,
                onClick = { onPageSelected(index) },
                icon = { Icon(if (selected) page.activeIcon else page.inactiveIcon, contentDescription = null) },
                label = { Text(page.title) },
            )
        }
        Spacer(Modifier.weight(1f))
        NavigationRailItem(
            selected = false,
            onClick = onNavigateToTuner,
            icon = { Icon(Icons.Default.GraphicEq, contentDescription = null) },
            label = { Text(stringResource(id = R.string.tuner_title)) },
        )
        NavigationRailItem(
            selected = false,
            onClick = onOpenSettings,
            icon = { Icon(Icons.Outlined.Settings, contentDescription = null) },
            label = { Text(stringResource(id = R.string.menu_section_settings)) },
        )
    }
}

@Composable
fun TabRowItem(selected: Boolean, inactiveIcon: ImageVector, activeIcon: ImageVector, title: String, onClick: () -> Unit) {
    Tab(
        icon = { Icon(imageVector =  if(selected) activeIcon else inactiveIcon, null) },
        text = { Text(title) },
        selected = selected,
        onClick = onClick
    )
}

//#region preview / classes for test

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
            onFavoriteSongListSortByChange = {},
            onPopularSongListSortByChange = {},
            onPlaylistsSortByChange = {},
            searchBarQuery = "",
            searchBarSuggestions = SearchSuggestionsUiState(),
            onTabSearchBarQueryChange = {},
            onTurnOnNowPlaying = {},
            onDismissNowPlayingBanner = {},
            onNavigateToSearch = {},
            onExportPlaylists = {},
            onImportPlaylists = {},
            onUserMessageShown = {},
            onStorageFullTryAgain = {},
            onCreatePlaylist = {_,_->},
            onToggleSongSelected = {},
            onClearSongSelection = {},
            onChooseSelectionTargetPlaylist = {},
            onCreateSelectionTargetPlaylist = {_,_->},
            onAddSelectedSongsToPlaylist = {},
            onThemeSelectionChange = {},
            onFontStyleSelectionChange = {},
            onAutoscrollModeSelectionChange = {},
            navigateToTabByTabId = { _, _ -> },
            navigateToPlaylistById = {},
            navigateToPlaylistEntryById = { _, _ -> },
            onNavigateToCreateTab = {},
            onNavigateToAccount = {},
            onNavigateToTuner = {},
            onNavigateToAdvancedSettings = {}
        )
    }
}


//#endregion
