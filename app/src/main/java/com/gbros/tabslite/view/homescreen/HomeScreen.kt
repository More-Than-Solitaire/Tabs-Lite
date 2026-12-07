package com.gbros.tabslite.view.homescreen

import android.app.Activity.RESULT_OK
import android.content.ContentResolver
import android.content.Intent
import android.content.res.Configuration
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.FavoriteBorder
import androidx.compose.material.icons.filled.Person
import androidx.compose.material.icons.outlined.Person
import androidx.compose.material3.CircularProgressIndicator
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
import androidx.compose.runtime.livedata.observeAsState
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.res.vectorResource
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.LiveData
import androidx.lifecycle.MutableLiveData
import androidx.navigation.NavController
import androidx.navigation.NavGraphBuilder
import androidx.navigation.compose.composable
import com.gbros.tabslite.appContainer
import com.gbros.tabslite.LoadingState
import com.gbros.tabslite.R
import com.gbros.tabslite.data.FontStyle
import com.gbros.tabslite.data.AutoscrollMode
import com.gbros.tabslite.data.PageTurnerMode
import com.gbros.tabslite.data.ThemeSelection
import com.gbros.tabslite.data.playlist.Playlist
import com.gbros.tabslite.data.playlist.PlaylistTab
import com.gbros.tabslite.data.playlist.TabSuggestion
import com.gbros.tabslite.ui.theme.AppTheme
import com.gbros.tabslite.view.playlists.PlaylistsSortBy
import com.gbros.tabslite.view.songlist.ISongListViewState
import com.gbros.tabslite.view.songlist.SongListView
import com.gbros.tabslite.view.songlist.SortBy
import com.gbros.tabslite.view.songlist.SortByDropdown
import com.gbros.tabslite.ui.search.SearchSuggestionsUiState
import com.gbros.tabslite.ui.search.TabsSearchBar
import com.gbros.tabslite.view.usermessage.UserMessage
import com.gbros.tabslite.view.usermessage.UserMessageSnackbarHost
import com.gbros.tabslite.viewmodel.HomeViewModel

const val HOME_ROUTE = "home"

fun NavController.popUpToHome() {
    if (!popBackStack(route = HOME_ROUTE, inclusive = false)) {
        // fallback if HOME_ROUTE wasn't on the back stack
        navigate(HOME_ROUTE)
    }
}

fun NavGraphBuilder.homeScreen(
    onNavigateToSearch: (String) -> Unit,
    onNavigateToTab: (String) -> Unit,
    onNavigateToPlaylist: (Int) -> Unit,
    onNavigateToPlaylistEntry: (Int) -> Unit,
    onNavigateToCreateTab: () -> Unit,
    onNavigateToAccount: () -> Unit,
    onNavigateToTuner: () -> Unit,
    onNavigateToAdvancedSettings: () -> Unit
) {
    composable(HOME_ROUTE) {
        val app = LocalContext.current.appContainer
        val viewModel: HomeViewModel = hiltViewModel<HomeViewModel, HomeViewModel.HomeViewModelFactory> { factory -> factory.create(dataAccess = app.dataAccess, tabs = app.tabs, playlistRepository = app.playlists, account = app.account) }
        HomeScreen(
            viewState = viewModel,
            favoriteSongListViewState = viewModel.favoriteSongListViewModel,
            onFavoriteSongListSortByChange = viewModel.favoriteSongListViewModel::onSortSelectionChange,
            popularSongListViewState = viewModel.popularSongListViewModel,
            onPopularSongListSortByChange = viewModel.popularSongListViewModel::onSortSelectionChange,
            onPlaylistsSortByChange = viewModel::sortPlaylists,
            searchBarQuery = viewModel.tabSearchBarViewModel.query,
            searchBarSuggestions = viewModel.tabSearchBarViewModel.suggestions.collectAsStateWithLifecycle().value,
            onTabSearchBarQueryChange = viewModel.tabSearchBarViewModel::onQueryChange,
            onNavigateToSearch = onNavigateToSearch,
            onExportPlaylists = viewModel::exportPlaylists,
            onImportPlaylists = viewModel::importPlaylists,
            onUserMessageShown = viewModel::onUserMessageShown,
            onCreatePlaylist = viewModel::createPlaylist,
            onThemeSelectionChange = viewModel::setAppTheme,
            onFontStyleSelectionChange = viewModel::setTextStyle,
            onPageTurnerModeSelectionChange = viewModel::setPageTurnerMode,
            onAutoscrollModeSelectionChange = viewModel::setAutoscrollMode,
            navigateToPlaylistById = onNavigateToPlaylist,
            navigateToTabByTabId = onNavigateToTab,
            navigateToPlaylistEntryById = onNavigateToPlaylistEntry,
            onNavigateToCreateTab = onNavigateToCreateTab,
            onNavigateToAccount = onNavigateToAccount,
            onNavigateToTuner = onNavigateToTuner,
            onNavigateToAdvancedSettings = onNavigateToAdvancedSettings
        )
    }
}

@Composable
fun HomeScreen(
    viewState: IHomeViewState,
    favoriteSongListViewState: ISongListViewState,
    onFavoriteSongListSortByChange: (SortBy) -> Unit,
    popularSongListViewState: ISongListViewState,
    onPopularSongListSortByChange: (SortBy) -> Unit,
    onPlaylistsSortByChange: (PlaylistsSortBy) -> Unit,
    searchBarQuery: String,
    searchBarSuggestions: SearchSuggestionsUiState,
    onTabSearchBarQueryChange: (query: String) -> Unit,
    onNavigateToSearch: (query: String) -> Unit,
    onExportPlaylists: (destinationFile: Uri, contentResolver: ContentResolver) -> Unit,
    onImportPlaylists: (sourceFile: Uri, contentResolver: ContentResolver) -> Unit,
    onUserMessageShown: () -> Unit,
    onCreatePlaylist: (title: String, description: String) -> Unit,
    onThemeSelectionChange: (ThemeSelection) -> Unit,
    onFontStyleSelectionChange: (FontStyle) -> Unit,
    onPageTurnerModeSelectionChange: (PageTurnerMode) -> Unit,
    onAutoscrollModeSelectionChange: (AutoscrollMode) -> Unit,
    navigateToTabByTabId: (id: String) -> Unit,
    navigateToPlaylistById: (id: Int) -> Unit,
    navigateToPlaylistEntryById: (id: Int) -> Unit,
    onNavigateToCreateTab: () -> Unit,
    onNavigateToAccount: () -> Unit,
    onNavigateToTuner: () -> Unit,
    onNavigateToAdvancedSettings: () -> Unit
) {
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
    val contentResolver = LocalContext.current.contentResolver

    // handle playlist data export
    val exportDataFilePickerActivityLauncher = rememberLauncherForActivityResult(contract = ActivityResultContracts.StartActivityForResult()) { result ->
        if (result.resultCode == RESULT_OK && result.data?.data != null) {
            onExportPlaylists(result.data!!.data!!, contentResolver)
        } // else: user cancelled the action
    }

    // handle playlist data import
    val importPlaylistsPickerLauncher = rememberLauncherForActivityResult(contract = ActivityResultContracts.GetContent()) { fileToImport ->
        if (fileToImport != null) {
            onImportPlaylists(fileToImport, contentResolver)
        } // else: user cancelled the action
    }

    if (showAboutDialog) {
        AboutDialog(
            selectedTheme = viewState.selectedAppTheme.observeAsState(ThemeSelection.System).value,
            selectedFontStyle = viewState.selectedFontStyle.observeAsState(FontStyle.Modern).value,
            selectedPageTurnerMode = viewState.selectedPageTurnerMode.observeAsState(PageTurnerMode.Autoscroll).value,
            selectedAutoscrollMode = viewState.selectedAutoscrollMode.observeAsState(AutoscrollMode.Timed).value,
            isPlus = viewState.isPlus.observeAsState(false).value,
            onDismissRequest = { showAboutDialog = false },
            onNavigateToAccount = {
                showAboutDialog = false
                onNavigateToAccount()
            },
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
            onNavigateToCreateTab = onNavigateToCreateTab,
            onNavigateToTuner = {
                showAboutDialog = false
                onNavigateToTuner()
            },
            onSwitchFontStyle = onFontStyleSelectionChange,
            onSwitchPageTurnerMode = onPageTurnerModeSelectionChange,
            onSwitchAutoscrollMode = onAutoscrollModeSelectionChange,
            onNavigateToAdvancedSettings = {
                showAboutDialog = false
                onNavigateToAdvancedSettings()
            }
        )
    }


    val content = @Composable {
        val columnModifier = if (LocalConfiguration.current.orientation == Configuration.ORIENTATION_LANDSCAPE) {
            Modifier
                .fillMaxWidth(0.4f)
        } else {
            Modifier
        }

        Column(
            modifier = columnModifier
        ) {
            TabsSearchBar(
                modifier = Modifier
                    .fillMaxWidth(),
                leadingIcon = {
                    IconButton(onClick = { showAboutDialog = true }) {
                        Box(modifier = Modifier) {
                            val importProgress = viewState.playlistImportProgress.observeAsState(0f)
                            CircularProgressIndicator(progress = { importProgress.value })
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
                onNavigateToTabById = navigateToTabByTabId,
                onNavigateToPlaylistEntryById = navigateToPlaylistEntryById
            )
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
                        selectedSort = favoriteSongListViewState.sortBy.observeAsState().value,
                        onOptionSelected = onFavoriteSongListSortByChange
                    )

                    // Popular page
                    1 -> SortByDropdown(
                        selectedSort = popularSongListViewState.sortBy.observeAsState().value,
                        onOptionSelected = onPopularSongListSortByChange
                    )

                    // Playlists page
                    2 -> SortByDropdown(
                        selectedSort = viewState.playlistsSortBy.observeAsState().value,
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
                // Favorites page
                0 -> SongListView(
                    viewState = favoriteSongListViewState,
                    emptyListText = stringResource(R.string.empty_favorites),
                    navigateToTabById = navigateToTabByTabId,
                    navigateToTabByPlaylistEntryId = navigateToPlaylistEntryById,
                    navigateByPlaylistEntryId = false,
                )

                // Popular page
                1 -> SongListView(
                    viewState = popularSongListViewState,
                    emptyListText = stringResource(R.string.empty_popular),
                    navigateToTabById = navigateToTabByTabId,
                    navigateToTabByPlaylistEntryId = navigateToPlaylistEntryById,
                    navigateByPlaylistEntryId = false,  // can't navigate by playlisty entry because the playlist entries get cleared and refreshed each time the activity starts (e.g. when device is rotated or dark mode is enabled)
                )

                // Playlists page
                2 -> PlaylistListView(
                    livePlaylists = viewState.playlists,
                    sharedSyncIds = viewState.sharedPlaylistSyncIds,
                    onCreatePlaylist = onCreatePlaylist,
                    navigateToPlaylistById = navigateToPlaylistById
                )
            }
        }
    }

    // adjust view based on device orientation
    if (LocalConfiguration.current.orientation == Configuration.ORIENTATION_LANDSCAPE) {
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
        message = viewState.userMessage.observeAsState(null).value,
        onMessageShown = onUserMessageShown
    )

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
    val viewState = HomeViewStateForTest(
        userMessage = MutableLiveData(null),
        playlistImportProgress = MutableLiveData(0.6f),
        playlists = MutableLiveData(listOf()),
        sharedPlaylistSyncIds = MutableLiveData(setOf()),
        playlistsSortBy = MutableLiveData(PlaylistsSortBy.Name),
        selectedAppTheme = MutableLiveData(ThemeSelection.System),
        selectedFontStyle = MutableLiveData(FontStyle.Modern),
        selectedPageTurnerMode = MutableLiveData(PageTurnerMode.Autoscroll),
        selectedAutoscrollMode = MutableLiveData(AutoscrollMode.Timed),
        isPlus = MutableLiveData(false)
    )

    val songListState = SongListViewStateForTest(
        songs = MutableLiveData(listOf()),
        sortBy = MutableLiveData(SortBy.DateAdded)
    )

    AppTheme {
        HomeScreen(
            viewState = viewState,
            favoriteSongListViewState = songListState,
            onFavoriteSongListSortByChange = {},
            popularSongListViewState = songListState,
            onPopularSongListSortByChange = {},
            onPlaylistsSortByChange = {},
            searchBarQuery = "",
            searchBarSuggestions = SearchSuggestionsUiState(),
            onTabSearchBarQueryChange = {},
            onNavigateToSearch = {},
            onExportPlaylists = {_,_->},
            onImportPlaylists = {_,_->},
            onUserMessageShown = {},
            onCreatePlaylist = {_,_->},
            onThemeSelectionChange = {},
            onFontStyleSelectionChange = {},
            onPageTurnerModeSelectionChange = {},
            onAutoscrollModeSelectionChange = {},
            navigateToTabByTabId = {},
            navigateToPlaylistById = {},
            navigateToPlaylistEntryById = {},
            onNavigateToCreateTab = {},
            onNavigateToAccount = {},
            onNavigateToTuner = {},
            onNavigateToAdvancedSettings = {}
        )
    }
}

private class HomeViewStateForTest(
    override val playlistImportProgress: LiveData<Float>,
    override val userMessage: LiveData<UserMessage?>,
    override val playlists: LiveData<List<Playlist>>,
    override val sharedPlaylistSyncIds: LiveData<Set<String>>,
    override val playlistsSortBy: LiveData<PlaylistsSortBy>,
    override val selectedAppTheme: LiveData<ThemeSelection>,
    override val selectedFontStyle: LiveData<FontStyle>,
    override val selectedPageTurnerMode: LiveData<PageTurnerMode>,
    override val selectedAutoscrollMode: LiveData<AutoscrollMode>,
    override val isPlus: LiveData<Boolean>
) : IHomeViewState

private class SongListViewStateForTest(
    override val songs: LiveData<List<PlaylistTab>>,
    override val sortBy: LiveData<SortBy>
) : ISongListViewState

//#endregion