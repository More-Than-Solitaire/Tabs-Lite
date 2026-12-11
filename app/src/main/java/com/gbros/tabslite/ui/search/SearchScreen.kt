package com.gbros.tabslite.ui.search

import android.util.Log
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
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.navigation.NavController
import androidx.navigation.NavGraphBuilder
import androidx.navigation.compose.composable
import androidx.navigation.toRoute
import com.gbros.tabslite.appContainer
import com.gbros.tabslite.LoadingState
import com.gbros.tabslite.R
import com.gbros.tabslite.data.tab.SongSearchResult
import com.gbros.tabslite.data.tab.Tab
import com.gbros.tabslite.data.tab.TabType
import com.gbros.tabslite.data.playlist.TabSuggestion
import com.gbros.tabslite.ui.common.Message
import com.gbros.tabslite.ui.common.stringRes
import com.gbros.tabslite.ui.theme.AppTheme
import com.gbros.tabslite.utilities.TAG
import com.gbros.tabslite.utilities.tryOpenUri
import com.gbros.tabslite.ui.common.CreateOnWeb
import com.gbros.tabslite.ui.common.ErrorCard
import com.gbros.tabslite.ui.common.InfoCard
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
data class ArtistSongsRoute(val artistId: String)

/**
 * Search results for picking the song a new tab is a version of. Includes songs still pending review.
 * [importUri] is a tab file being imported, passed on to the editor once the song is picked.
 */
@Serializable
data class SongSelectionRoute(val query: String, val importUri: String? = null)

fun NavController.navigateToSearch(query: String) {
    navigate(SearchRoute(query))
}

fun NavController.navigateToArtistIdSongList(artistId: String) {
    Log.d(TAG, "navigating to artist $artistId song list")
    navigate(ArtistSongsRoute(artistId))
}

fun NavController.navigateToSongSelection(query: String, importUri: String? = null) {
    navigate(SongSelectionRoute(query, importUri))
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
) {
    composable<SearchRoute> { navBackStackEntry ->
        SearchDestination(
            query = navBackStackEntry.toRoute<SearchRoute>().query,
            onNavigateToSongId = onNavigateToSongId,
            onNavigateToSearch = onNavigateToSearch,
            onNavigateBack = onNavigateBack,
            onNavigateToTabByTabId = onNavigateToTabByTabId,
            onNavigateToPlaylistEntryByEntryId = onNavigateToPlaylistEntryByEntryId,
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
    onNavigateBack: () -> Unit
) {
    composable<ArtistSongsRoute> { navBackStackEntry ->
        SearchDestination(
            artistId = navBackStackEntry.toRoute<ArtistSongsRoute>().artistId,
            onNavigateToSongId = onNavigateToSongId,
            onNavigateToSearch = onNavigateToSearch,
            onNavigateBack = onNavigateBack,
            onNavigateToTabByTabId = onNavigateToTabByTabId,
            onNavigateToPlaylistEntryByEntryId = onNavigateToPlaylistEntryByEntryId,
        )
    }
}

/**
 * Pick the song a new tab is a version of. The tab file being imported, if any, is passed on with it.
 */
fun NavGraphBuilder.selectSongByTitleScreen(
    onNavigateToSongId: (songId: String, importUri: String?) -> Unit,
    onNavigateToSearch: (query: String, importUri: String?) -> Unit,
    onNavigateToCreateNewSong: (songName: String, importUri: String?) -> Unit,
    onNavigateBack: () -> Unit,
) {
    composable<SongSelectionRoute> { navBackStackEntry ->
        val route = navBackStackEntry.toRoute<SongSelectionRoute>()
        SearchDestination(
            query = route.query,
            allowPending = true,
            letUserChooseTypes = false,
            onNavigateToSongId = { songId, _ -> onNavigateToSongId(songId, route.importUri) },
            onNavigateToSearch = { query -> onNavigateToSearch(query, route.importUri) },
            onNavigateBack = onNavigateBack,
            onNavigateToCreateNewSong = { songName -> onNavigateToCreateNewSong(songName, route.importUri) },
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
    allowPending: Boolean = false,
    letUserChooseTypes: Boolean = true,
    onNavigateToSongId: (songId: String, type: TabType?) -> Unit,
    onNavigateToSearch: (String) -> Unit,
    onNavigateBack: () -> Unit,
    onNavigateToTabByTabId: ((tabId: String) -> Unit)? = null,
    onNavigateToPlaylistEntryByEntryId: ((playlistEntryId: Int) -> Unit)? = null,
    onNavigateToCreateNewSong: ((String) -> Unit)? = null,
) {
    val app = LocalContext.current.appContainer
    val viewModel = viewModel { SearchViewModel(query, artistId, allowPending, letUserChooseTypes, app.tabs, app.settings, app.nowPlaying, app.edition) }
    val state by viewModel.state.collectAsStateWithLifecycle()
    val searchBarSuggestions by viewModel.tabSearchBarViewModel.suggestions.collectAsStateWithLifecycle()

    // what the search field shows is kept here, so typing never waits on the ViewModel
    var searchBarQuery by remember { mutableStateOf(viewModel.tabSearchBarViewModel.query) }
    SearchScreen(
        state = state,
        searchBarQuery = searchBarQuery,
        searchBarSuggestions = searchBarSuggestions,
        onMoreSearchResultsNeeded = viewModel::onMoreSearchResultsNeeded,
        onTabSearchBarQueryChange = { searchBarQuery = it; viewModel.tabSearchBarViewModel.onQueryChange(it) },
        onTurnOnNowPlaying = viewModel.tabSearchBarViewModel::onTurnOnNowPlaying,
        onDismissNowPlayingBanner = viewModel.tabSearchBarViewModel::onDismissNowPlayingBanner,
        onNavigateToSongVersionsBySongId = onNavigateToSongId,
        onNavigateBack = onNavigateBack,
        onNavigateToSearch = onNavigateToSearch,
        onNavigateToTabByTabId = onNavigateToTabByTabId,
        onNavigateToPlaylistEntryByEntryId = onNavigateToPlaylistEntryByEntryId,
        onNavigateToCreateNewSong = onNavigateToCreateNewSong,
        onTypeToggled = viewModel::onTypeToggled,
    )
}

@Composable
fun SearchScreen(
    state: SearchUiState,
    searchBarQuery: String,
    searchBarSuggestions: SearchSuggestionsUiState,
    onMoreSearchResultsNeeded: () -> Unit,
    onTabSearchBarQueryChange: (newQuery: String) -> Unit,
    onTurnOnNowPlaying: () -> Unit,
    onDismissNowPlayingBanner: () -> Unit,
    onNavigateToSongVersionsBySongId: (songId: String, type: TabType?) -> Unit,
    onNavigateBack: () -> Unit,
    onNavigateToSearch: (query: String) -> Unit,
    onNavigateToTabByTabId: ((tabId: String) -> Unit)? = null,
    onNavigateToPlaylistEntryByEntryId: ((playlistEntryId: Int) -> Unit)? = null,
    onNavigateToCreateNewSong: ((String) -> Unit)? = null,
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

        if (onNavigateToCreateNewSong != null) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    modifier = Modifier.padding(horizontal = 8.dp),
                    text = "Song doesn't exist yet?",
                    color = MaterialTheme.colorScheme.onBackground
                )
                Spacer(modifier = Modifier.weight(1f))
                // without accounts, songs are added on the website
                val uriHandler = LocalUriHandler.current
                TextButton(onClick = { if (state.accountsAvailable) onNavigateToCreateNewSong(state.query) else uriHandler.tryOpenUri(CreateOnWeb.newSong(state.query)) }) { Text(text = "Create a new song") }
            }
        }

        if (state.loadingState is LoadingState.Error) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(all = 24.dp), contentAlignment = Alignment.Center
            ) {
                ErrorCard(text = stringResource((state.loadingState as LoadingState.Error).message.stringRes()))
            }
        } else if (state.loadingState is LoadingState.Success && state.results.isEmpty()) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(all = 24.dp), contentAlignment = Alignment.Center
            ) {
                InfoCard(text = stringResource(id = R.string.message_no_search_results))
            }
        } else {
            LazyColumn(verticalArrangement = Arrangement.spacedBy(4.dp), state = lazyColumnState) {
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
            }
        }

    }

    LaunchedEffect(key1 = lazyColumnState.canScrollForward, key2 = state.loadingState, key3 = state.results) {
        if (!lazyColumnState.canScrollForward && (!state.allResultsLoaded)){
            onMoreSearchResultsNeeded()
        }
    }

    BackHandler {
        onNavigateBack()
    }
}


/**
 * Chips that pick which kinds of tab the results include
 */
@Composable
private fun TabTypeFilter(selectedTypes: Set<TabType>, onTypeToggled: (TabType) -> Unit) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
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
@Preview
private fun SearchScreenPreview() {
    AppTheme {
        SearchScreen(
            state = SearchUiState(query = "my song", results = resultsForPreview, selectedTypes = setOf(TabType.Chords, TabType.Tabs)),
            searchBarQuery = "my song",
            searchBarSuggestions = SearchSuggestionsUiState(tabs = listOf(TabSuggestion(Tab("0"), entryId = null, playlistId = null))),
            onMoreSearchResultsNeeded = {},
            onNavigateToSongVersionsBySongId = { _, _ -> },
            onNavigateBack = {},
            onNavigateToSearch = {},
            onTabSearchBarQueryChange = {},
            onTurnOnNowPlaying = {},
            onDismissNowPlayingBanner = {},
            onNavigateToTabByTabId = {},
            onNavigateToPlaylistEntryByEntryId = {},
            onNavigateToCreateNewSong = {}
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
