package com.gbros.tabslite.ui.home

import android.app.Activity.RESULT_OK
import android.content.Intent
import android.content.res.Configuration
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.FavoriteBorder
import androidx.compose.material.icons.filled.Person
import androidx.compose.material.icons.outlined.Person
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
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
import androidx.compose.ui.platform.LocalConfiguration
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
import com.gbros.tabslite.ui.common.LocalInListPane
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
        TabListDetail(tabPane) { openTab ->
            HomeScreen(
                state = state,
                onFavoriteSongListSortByChange = viewModel::sortFavorites,
                onPopularSongListSortByChange = viewModel::sortPopular,
                onPlaylistsSortByChange = viewModel::sortPlaylists,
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
    // landscape puts the search bar beside the lists, but not in the narrow pane beside a tab
    val isLandscape = LocalConfiguration.current.orientation == Configuration.ORIENTATION_LANDSCAPE && !LocalInListPane.current
    val pagerState = rememberPagerState(initialPage = 0, pageCount = { 3 })
    val secondaryPagerState = rememberPagerState(initialPage = 0, pageCount = { 3 })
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


    val content = @Composable {
        val columnModifier = if (isLandscape) {
            Modifier
                .fillMaxWidth(0.4f)
        } else {
            Modifier
        }

        Column(
            modifier = columnModifier
        ) {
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

                // while songs are picked from Favorites or Popular, a bar to add them to a playlist covers the search bar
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
            PrimaryTabRow (
                selectedTabIndex = pagerState.currentPage,
                containerColor = Color.Unspecified
            ) {
                TabRowItem(
                    selected = pagerState.currentPage == 0,
                    inactiveIcon = Icons.Default.FavoriteBorder,
                    activeIcon = Icons.Filled.Favorite,
                    title = stringResource(id = R.string.title_favorites_playlist)
                ) {
                    pagerNav = if (pagerNav != 0) 0 else -1
                }
                TabRowItem(
                    selected = pagerState.currentPage == 1,
                    inactiveIcon = Icons.Outlined.Person,
                    activeIcon = Icons.Filled.Person,
                    title = stringResource(id = R.string.title_popular_playlist)
                ) {
                    pagerNav = if (pagerNav != 1) 1 else -1
                }
                TabRowItem(
                    selected = pagerState.currentPage == 2,
                    inactiveIcon = ImageVector.vectorResource(R.drawable.ic_playlist_play_light),
                    activeIcon = ImageVector.vectorResource(R.drawable.ic_playlist_play),
                    title = stringResource(id = R.string.title_playlists_page)
                ) {
                    pagerNav = if (pagerNav != 2) 2 else -1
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
                when (page) {
                    // Favorites page
                    0 -> SortByDropdown(
                        selectedSort = state.favorites.sortBy,
                        onOptionSelected = onFavoriteSongListSortByChange
                    )

                    // Popular page
                    1 -> SortByDropdown(
                        selectedSort = state.popular.sortBy,
                        onOptionSelected = onPopularSongListSortByChange
                    )

                    // Playlists page
                    2 -> SortByDropdown(
                        selectedSort = state.playlistsSortBy,
                        onOptionSelected = onPlaylistsSortByChange
                    )
                }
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
            when (page) {
                // Favorites page, where tabs the user writes are saved, so it's where a new one starts
                0 -> Box(modifier = Modifier.fillMaxSize()) {
                    SongListView(
                        songs = state.favorites.songs,
                        emptyListText = stringResource(R.string.empty_favorites),
                        navigateToTabById = { navigateToTabByTabId(it, TabSource.FAVORITES) },
                        navigateToTabByPlaylistEntryId = { navigateToPlaylistEntryById(it, TabSource.FAVORITES) },
                        navigateByPlaylistEntryId = false,
                        selectedEntryIds = state.selection.selectedEntryIds,
                        onToggleSelected = onToggleSongSelected,
                    )
                    // without accounts, tabs are written on the website, from the menu
                    if (state.createTabOnWebUrl == null && !state.selection.isSelecting) {
                        FloatingActionButton(
                            onClick = { onNavigateToCreateTab(null) },
                            modifier = Modifier
                                .padding(16.dp)
                                .align(Alignment.BottomEnd)
                                .navigationBarsPadding()
                        ) {
                            Icon(imageVector = Icons.Default.Edit, contentDescription = stringResource(id = R.string.title_create_tab))
                        }
                    }
                }

                // Popular page
                1 -> SongListView(
                    songs = state.popular.songs,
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
                    onCreatePlaylist = onCreatePlaylist,
                    navigateToPlaylistById = navigateToPlaylistById
                )
            }
        }
    }

    // adjust view based on device orientation
    if (isLandscape) {
        Row (
            modifier = Modifier
                .windowInsetsPadding(WindowInsets(
                    left = WindowInsets.safeDrawing.getLeft(LocalDensity.current, LocalLayoutDirection.current),
                    right = WindowInsets.safeDrawing.getRight(LocalDensity.current, LocalLayoutDirection.current)
                )),
            horizontalArrangement = Arrangement.spacedBy(4.dp),
            content = {
                content()
            }
        )
    } else {
        Column(
            modifier = Modifier
                .windowInsetsPadding(WindowInsets(
                    left = WindowInsets.safeDrawing.getLeft(LocalDensity.current, LocalLayoutDirection.current),
                    right = WindowInsets.safeDrawing.getRight(LocalDensity.current, LocalLayoutDirection.current),
                    top = WindowInsets.safeDrawing.getTop(LocalDensity.current)
                )),
            content = {
                content()
            }
        )
    }

    // result of a playlist import or export; drawn last so it's on top of the content
    UserMessageSnackbarHost(
        message = state.userMessage,
        onMessageShown = onUserMessageShown
    )

    LaunchedEffect(pagerState) {
        snapshotFlow { pagerState.settledPage }.collect { onPageViewed(it) }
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
    device = "spec:width=411dp,height=891dp,dpi=420,isRound=false,chinSize=0dp,orientation=landscape"
)
@Preview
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
