package com.gbros.tabslite.ui.search

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Check
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.navigation.NavController
import androidx.navigation.NavGraphBuilder
import androidx.navigation.compose.composable
import androidx.navigation.toRoute
import com.gbros.tabslite.utilities.AppLog
import com.gbros.tabslite.appContainer
import com.gbros.tabslite.LoadingState
import com.gbros.tabslite.R
import com.gbros.tabslite.data.tab.SongSearchResult
import com.gbros.tabslite.data.tab.Tab
import com.gbros.tabslite.data.tab.TabType
import com.gbros.tabslite.data.playlist.TabSuggestion
import com.gbros.tabslite.ui.common.TabListDetail
import com.gbros.tabslite.ui.common.TabPane
import com.gbros.tabslite.ui.common.TabTarget
import com.gbros.tabslite.utilities.UsageMetrics.TabSource
import com.gbros.tabslite.ui.common.Message
import com.gbros.tabslite.ui.common.PhoneAndTabletPreviews
import com.gbros.tabslite.ui.common.stringRes
import com.gbros.tabslite.ui.theme.AppTheme
import com.gbros.tabslite.utilities.TAG
import com.gbros.tabslite.utilities.openWebPage
import com.gbros.tabslite.ui.common.ErrorCard
import com.gbros.tabslite.ui.common.CenteredListWidth
import com.gbros.tabslite.ui.common.navigationBarPadding
import com.gbros.tabslite.ui.common.InfoCard
import com.gbros.tabslite.ui.common.ListMaxWidth
import com.gbros.tabslite.ui.common.readableWidth
import com.gbros.tabslite.ui.common.label
import kotlinx.serialization.Serializable


/**
 * Search results for a query, as typed in a search bar
 */
@Serializable
data class SearchRoute(val query: String)

/**
 * Every song by an artist, from an artist name on a tab
 */
@Serializable
data class ArtistSongsRoute(val artistId: String, val artistName: String = "")

fun NavController.navigateToSearch(query: String) {
    navigate(SearchRoute(query))
}

fun NavController.navigateToArtistIdSongList(artistId: String, artistName: String) {
    AppLog.d(TAG, "navigating to artist $artistId song list")
    navigate(ArtistSongsRoute(artistId, artistName))
}

/**
 * Search by title (the normal search)
 */
fun NavGraphBuilder.searchByTitleScreen(
    onNavigateToSongId: (songId: String, type: TabType?) -> Unit,
    onNavigateToSearch: (String) -> Unit,
    onNavigateToTabByTabId: (tabId: String) -> Unit,
    onNavigateToPlaylistEntryByEntryId: (playlistEntryId: Int) -> Unit,
    onNavigateBack: () -> Unit,
    onNavigateToCreateTab: (songQuery: String) -> Unit,
    /** Shows a tab beside the results on a wide window */
    tabPane: TabPane? = null,
) {
    composable<SearchRoute> { navBackStackEntry ->
        SearchDestination(
            query = navBackStackEntry.toRoute<SearchRoute>().query,
            onNavigateToSongId = onNavigateToSongId,
            onNavigateToSearch = onNavigateToSearch,
            onNavigateBack = onNavigateBack,
            onNavigateToTabByTabId = onNavigateToTabByTabId,
            onNavigateToPlaylistEntryByEntryId = onNavigateToPlaylistEntryByEntryId,
            onNavigateToCreateTab = onNavigateToCreateTab,
            tabPane = tabPane,
        )
    }
}

/**
 * Every song by an artist
 */
fun NavGraphBuilder.listSongsByArtistIdScreen(
    onNavigateToSongId: (songId: String, type: TabType?) -> Unit,
    onNavigateToSearch: (String) -> Unit,
    onNavigateToTabByTabId: (tabId: String) -> Unit,
    onNavigateToPlaylistEntryByEntryId: (playlistEntryId: Int) -> Unit,
    onNavigateBack: () -> Unit,
    /** Shows a tab beside the results on a wide window */
    tabPane: TabPane? = null,
) {
    composable<ArtistSongsRoute> { navBackStackEntry ->
        SearchDestination(
            artistId = navBackStackEntry.toRoute<ArtistSongsRoute>().artistId,
            artistName = navBackStackEntry.toRoute<ArtistSongsRoute>().artistName,
            onNavigateToSongId = onNavigateToSongId,
            onNavigateToSearch = onNavigateToSearch,
            onNavigateBack = onNavigateBack,
            onNavigateToTabByTabId = onNavigateToTabByTabId,
            onNavigateToPlaylistEntryByEntryId = onNavigateToPlaylistEntryByEntryId,
            tabPane = tabPane,
        )
    }
}

/**
 * Connects a [SearchViewModel] to the [SearchScreen], for each of the routes above
 */
@Composable
private fun SearchDestination(
    query: String = "",
    artistId: String? = null,
    artistName: String = "",
    letUserChooseTypes: Boolean = true,
    onNavigateToSongId: (songId: String, type: TabType?) -> Unit,
    onNavigateToSearch: (String) -> Unit,
    onNavigateBack: () -> Unit,
    onNavigateToTabByTabId: ((tabId: String) -> Unit)? = null,
    onNavigateToPlaylistEntryByEntryId: ((playlistEntryId: Int) -> Unit)? = null,
    onNavigateToCreateTab: ((String) -> Unit)? = null,
    tabPane: TabPane? = null,
) {
    val app = LocalContext.current.appContainer
    val viewModel = viewModel { SearchViewModel(query, artistId, letUserChooseTypes, app.tabs, app.settings, app.nowPlaying, app.account, artistName) }
    val state by viewModel.state.collectAsStateWithLifecycle()
    val searchBarSuggestions by viewModel.tabSearchBarViewModel.suggestions.collectAsStateWithLifecycle()

    // what the search field shows is kept here, so typing never waits on the ViewModel
    var searchBarQuery by remember { mutableStateOf(viewModel.tabSearchBarViewModel.query) }
    TabListDetail(tabPane) { openTab ->
        SearchScreen(
            state = state,
            searchBarQuery = searchBarQuery,
            searchBarSuggestions = searchBarSuggestions,
            onMoreSearchResultsNeeded = viewModel::onMoreSearchResultsNeeded,
            onRetry = viewModel::onRetry,
            onTabSearchBarQueryChange = { searchBarQuery = it; viewModel.tabSearchBarViewModel.onQueryChange(it) },
            onTurnOnNowPlaying = viewModel.tabSearchBarViewModel::onTurnOnNowPlaying,
            onDismissNowPlayingBanner = viewModel.tabSearchBarViewModel::onDismissNowPlayingBanner,
            onNavigateToSongVersionsBySongId = onNavigateToSongId,
            onNavigateBack = onNavigateBack,
            onNavigateToSearch = onNavigateToSearch,
            onNavigateToTabByTabId = onNavigateToTabByTabId?.let { navigate ->
                { id -> openTab(TabTarget.Tab(id, TabSource.SEARCH)) { navigate(id) } }
            },
            onNavigateToPlaylistEntryByEntryId = onNavigateToPlaylistEntryByEntryId?.let { navigate ->
                { id -> openTab(TabTarget.PlaylistEntry(id, TabSource.SEARCH)) { navigate(id) } }
            },
            onNavigateToCreateTab = onNavigateToCreateTab,
            onTypeToggled = viewModel::onTypeToggled,
        )
    }
}

@Composable
fun SearchScreen(
    state: SearchUiState,
    searchBarQuery: String,
    searchBarSuggestions: SearchSuggestionsUiState,
    onMoreSearchResultsNeeded: () -> Unit,
    onRetry: () -> Unit,
    onTabSearchBarQueryChange: (newQuery: String) -> Unit,
    onTurnOnNowPlaying: () -> Unit,
    onDismissNowPlayingBanner: () -> Unit,
    onNavigateToSongVersionsBySongId: (songId: String, type: TabType?) -> Unit,
    onNavigateBack: () -> Unit,
    onNavigateToSearch: (query: String) -> Unit,
    onNavigateToTabByTabId: ((tabId: String) -> Unit)? = null,
    onNavigateToPlaylistEntryByEntryId: ((playlistEntryId: Int) -> Unit)? = null,
    onNavigateToCreateTab: ((String) -> Unit)? = null,
    tabPane: TabPane? = null,
    onTypeToggled: (TabType) -> Unit = {},
) {
    val lazyColumnState = rememberLazyListState()
    var needMoreSearchResults by remember { mutableStateOf(true) }

    // remember that we bumped into the end until we get more results
    needMoreSearchResults = needMoreSearchResults || !lazyColumnState.canScrollForward

    Column(
        modifier = Modifier
            .background(color = MaterialTheme.colorScheme.background)
    ) {
        TabsSearchBar(
            modifier = Modifier
                .fillMaxWidth()
                .padding(bottom = 8.dp),
            leadingIcon = {
                IconButton(onClick = onNavigateBack) {
                    Icon(Icons.AutoMirrored.Filled.ArrowBack, stringResource(id = R.string.generic_action_back))
                }
            },
            query = searchBarQuery,
            suggestions = searchBarSuggestions,
            onSearch = onNavigateToSearch,
            onQueryChange = onTabSearchBarQueryChange,
            onTurnOnNowPlaying = onTurnOnNowPlaying,
            onDismissNowPlayingBanner = onDismissNowPlayingBanner,
            onNavigateToTabById = onNavigateToTabByTabId,
            onNavigateToPlaylistEntryById = onNavigateToPlaylistEntryByEntryId
        )

        state.selectedTypes?.let { selectedTypes ->
            TabTypeFilter(selectedTypes = selectedTypes, onTypeToggled = onTypeToggled)
        }

        // without accounts, tabs are written on the website
        val context = LocalContext.current
        val writeTab: (() -> Unit)? = onNavigateToCreateTab?.takeIf { state.query.isNotBlank() }?.let { navigate ->
            {
                val onWeb = state.createTabOnWebUrl
                if (onWeb == null) navigate(state.query) else context.openWebPage(onWeb)
            }
        }

        val error = state.loadingState as? LoadingState.Error
        if (error != null && state.results.isEmpty()) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(all = 24.dp), contentAlignment = Alignment.Center
            ) {
                SearchErrorCard(error = error, onRetry = onRetry)
            }
        } else if (state.loadingState is LoadingState.Success && state.results.isEmpty()) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(all = 24.dp), contentAlignment = Alignment.Center
            ) {
                Column {
                    InfoCard(text = stringResource(id = R.string.message_no_search_results))
                    writeTab?.let { WriteTabRow(query = state.query, onClick = it) }
                }
            }
        } else {
            CenteredListWidth(contentPadding = navigationBarPadding()) { sides ->
                LazyColumn(verticalArrangement = Arrangement.spacedBy(4.dp), state = lazyColumnState, contentPadding = sides) {
                    items(items = state.results, key = { it.song.songId }) { result ->
                        SearchResultCard(result) {
                            onNavigateToSongVersionsBySongId(result.song.songId, result.firstType)
                        }
                    }

                    // extra item at the end to display the circular progress indicator if we're still loading
                    item {
                        Row(
                            horizontalArrangement = Arrangement.Center,
                            verticalAlignment = Alignment.Top,
                            modifier = Modifier
                                .defaultMinSize(minHeight = 48.dp)
                                .fillMaxWidth()
                                .padding(top = 4.dp)
                        ) {
                            if (state.loadingState is LoadingState.Loading) {
                                CircularProgressIndicator()
                            }
                        }
                    }

                    // a later page failed: the results so far stay, and the page can be tried again
                    if (error != null) {
                        item { SearchErrorCard(error = error, onRetry = onRetry) }
                    }

                    // once the results so far have shown, for a song that isn't among them
                    if (writeTab != null && state.loadingState !is LoadingState.Loading) {
                        item { WriteTabRow(query = state.query, onClick = writeTab) }
                    }
                }
            }
        }

    }

    // not after an error, which waits for Try again (otherwise a failing network is asked again and again)
    LaunchedEffect(key1 = lazyColumnState.canScrollForward, key2 = state.loadingState, key3 = state.results) {
        if (!lazyColumnState.canScrollForward && !state.allResultsLoaded && state.loadingState !is LoadingState.Error) {
            onMoreSearchResultsNeeded()
        }
    }

    BackHandler {
        onNavigateBack()
    }
}


/**
 * Why a page of results couldn't be loaded, with a button to try again
 */
@Composable
private fun SearchErrorCard(error: LoadingState.Error, onRetry: () -> Unit) {
    ErrorCard(text = stringResource(error.message.stringRes())) {
        TextButton(onClick = onRetry) {
            Text(text = stringResource(id = R.string.generic_action_try_again))
        }
    }
}

/**
 * Offers to write a tab for the song that was searched for, for when it isn't among the results
 */
@Composable
private fun WriteTabRow(query: String, onClick: () -> Unit) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 8.dp, vertical = 8.dp)
    ) {
        Text(
            text = stringResource(id = R.string.message_song_not_found),
            color = MaterialTheme.colorScheme.onBackground,
            modifier = Modifier.padding(horizontal = 8.dp)
        )
        TextButton(onClick = onClick) {
            Text(text = stringResource(id = R.string.action_write_tab_for, query.trim()), maxLines = 2, overflow = TextOverflow.Ellipsis)
        }
    }
}

/**
 * Chips that pick which kinds of tab the results include
 */
@Composable
private fun TabTypeFilter(selectedTypes: Set<TabType>, onTypeToggled: (TabType) -> Unit) {
    Row(
        modifier = Modifier
            .readableWidth(ListMaxWidth)
            .horizontalScroll(rememberScrollState())
            .padding(horizontal = 8.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        for (type in TabType.entries) {
            val selected = type in selectedTypes
            FilterChip(
                selected = selected,
                onClick = { onTypeToggled(type) },
                label = { Text(type.label()) },
                leadingIcon = if (selected) {
                    { Icon(Icons.Filled.Check, contentDescription = null, modifier = Modifier.size(FilterChipDefaults.IconSize)) }
                } else null,
            )
        }
    }
}

//#region preview

private val tabForPreview = Tab(tabId = "1", songId = "0", songName = "Long Time Ago", songGenre = "rock", artistName = "CoolGuyz", artistId = "1", versionsCount = 5, type = "Chords", version = 1, votes = 4, rating = 3.6, date = 1234, tonalityName = "C", difficulty = "expert", capo = 2, contributorUserName = "Joe Blow")

private val resultsForPreview = listOf(
    SongSearchResult(tabForPreview, mapOf(TabType.Chords to 6, TabType.Tabs to 3)),
    SongSearchResult(tabForPreview.copy(tabId = "2", songId = "1", artistName = "Other Band"), mapOf(TabType.Chords to 2)),
    SongSearchResult(tabForPreview.copy(tabId = "3", songId = "2", artistName = "Third Band"), mapOf(TabType.Tabs to 1)),
)

@Composable
@PhoneAndTabletPreviews
private fun SearchScreenPreview() {
    AppTheme {
        SearchScreen(
            state = SearchUiState(query = "my song", results = resultsForPreview, selectedTypes = setOf(TabType.Chords, TabType.Tabs)),
            searchBarQuery = "my song",
            searchBarSuggestions = SearchSuggestionsUiState(tabs = listOf(TabSuggestion(Tab("0"), entryId = null, playlistId = null))),
            onMoreSearchResultsNeeded = {},
            onRetry = {},
            onNavigateToSongVersionsBySongId = { _, _ -> },
            onNavigateBack = {},
            onNavigateToSearch = {},
            onTabSearchBarQueryChange = {},
            onTurnOnNowPlaying = {},
            onDismissNowPlayingBanner = {},
            onNavigateToTabByTabId = {},
            onNavigateToPlaylistEntryByEntryId = {},
            onNavigateToCreateTab = {}
        )
    }
}

@Composable
@Preview
private fun SearchScreenPreviewError() {
    AppTheme {
        SearchScreen(
            state = SearchUiState(query = "my song", results = resultsForPreview.take(1), loadingState = LoadingState.Error(Message.SearchUnexpectedError)),
            searchBarQuery = "my song",
            searchBarSuggestions = SearchSuggestionsUiState(),
            onMoreSearchResultsNeeded = {},
            onRetry = {},
            onNavigateToSongVersionsBySongId = { _, _ -> },
            onNavigateBack = {},
            onNavigateToSearch = {},
            onTabSearchBarQueryChange = {},
            onTurnOnNowPlaying = {},
            onDismissNowPlayingBanner = {},
            onNavigateToTabByTabId = {},
            onNavigateToPlaylistEntryByEntryId = {}
        )
    }
}

//#endregion
