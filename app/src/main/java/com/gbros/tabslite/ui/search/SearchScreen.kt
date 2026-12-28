package com.gbros.tabslite.ui.search

import androidx.compose.foundation.clickable
import com.gbros.tabslite.ui.common.SongListItem
import com.gbros.tabslite.ui.common.RemovableFilterChip
import com.gbros.tabslite.data.tag.SongTag
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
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
import androidx.compose.material.icons.filled.Check
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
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
import com.gbros.tabslite.utilities.openWebPage
import com.gbros.tabslite.ui.common.ErrorCard
import com.gbros.tabslite.ui.common.CenteredListWidth
import com.gbros.tabslite.ui.common.navigationBarPadding
import com.gbros.tabslite.ui.common.InfoCard
import com.gbros.tabslite.ui.common.ListMaxWidth
import com.gbros.tabslite.ui.common.readableWidth
import com.gbros.tabslite.ui.common.label
import kotlinx.serialization.Serializable


/** Search results for a query, as typed in a search bar; with [tagIds], of the user's songs that have all of those tags */
@Serializable
data class SearchRoute(val query: String, val tagIds: List<Int> = emptyList())

/** Every song by an artist, from an artist name on a tab */
@Serializable
data class ArtistSongsRoute(val artistId: String, val artistName: String = "")

/** Opens the search results for [query], only of songs with all the tags [tagIds] if there are any */
fun NavController.navigateToSearch(query: String, tagIds: Set<Int>) {
    navigate(SearchRoute(query, tagIds.toList()))
}

/** Opens every song by the artist with [artistId] */
fun NavController.navigateToArtistSongs(artistId: String, artistName: String) {
    navigate(ArtistSongsRoute(artistId, artistName))
}

/** Registers the search results' destination: search by title (the normal search) */
fun NavGraphBuilder.searchScreen(
    onNavigateToSongId: (songId: String, type: TabType?) -> Unit,
    onNavigateToSearch: (query: String, tagIds: Set<Int>) -> Unit,
    onNavigateToTabByTabId: (tabId: String) -> Unit,
    onNavigateToPlaylistEntryByEntryId: (playlistEntryId: Int) -> Unit,
    onNavigateBack: () -> Unit,
    onNavigateToCreateTab: (songQuery: String) -> Unit,
    /** Shows a tab beside the results on a wide window */
    tabPane: TabPane? = null,
) {
    composable<SearchRoute> { navBackStackEntry ->
        val route = navBackStackEntry.toRoute<SearchRoute>()
        SearchDestination(
            query = route.query,
            tagIds = route.tagIds.toSet(),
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

/** Registers the destination with every song by an artist */
fun NavGraphBuilder.artistSongsScreen(
    onNavigateToSongId: (songId: String, type: TabType?) -> Unit,
    onNavigateToSearch: (query: String, tagIds: Set<Int>) -> Unit,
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

/** Connects a [SearchViewModel] to the [SearchScreen], for each of the routes above */
@Composable
private fun SearchDestination(
    query: String = "",
    tagIds: Set<Int> = emptySet(),
    artistId: String? = null,
    artistName: String = "",
    onNavigateToSongId: (songId: String, type: TabType?) -> Unit,
    onNavigateToSearch: (query: String, tagIds: Set<Int>) -> Unit,
    onNavigateBack: () -> Unit,
    onNavigateToTabByTabId: (tabId: String) -> Unit,
    onNavigateToPlaylistEntryByEntryId: (playlistEntryId: Int) -> Unit,
    onNavigateToCreateTab: ((String) -> Unit)? = null,
    tabPane: TabPane?,
) {
    val app = LocalContext.current.appContainer
    val viewModel = viewModel { SearchViewModel(query, artistId, app.tabs, app.tags, app.settings, app.account, artistName, tagIds) }
    val state by viewModel.state.collectAsStateWithLifecycle()
    val searchBar = rememberTabsSearchBarState(viewModel.tabSearchBarViewModel)

    TabListDetail(tabPane) { openTab ->
        SearchScreen(
            state = state,
            searchBar = searchBar,
            onMoreSearchResultsNeeded = viewModel::onMoreSearchResultsNeeded,
            onRetry = viewModel::onRetry,
            onNavigateToSongVersions = onNavigateToSongId,
            onNavigateBack = onNavigateBack,
            onNavigateToSearch = onNavigateToSearch,
            onNavigateToTab = { id -> openTab(TabTarget.Tab(id, TabSource.SEARCH)) { onNavigateToTabByTabId(id) } },
            onNavigateToPlaylistEntry = { id -> openTab(TabTarget.PlaylistEntry(id, TabSource.SEARCH)) { onNavigateToPlaylistEntryByEntryId(id) } },
            onNavigateToCreateTab = onNavigateToCreateTab,
            onTypeToggled = viewModel::onTypeToggled,
            onSearchAllTypes = viewModel::onSearchAllTypes,
        )
    }
}

/** Song search results, with the search bar, type filter and paging as the list scrolls to the end */
@Composable
fun SearchScreen(
    state: SearchUiState,
    searchBar: TabsSearchBarState,
    onMoreSearchResultsNeeded: () -> Unit,
    onRetry: () -> Unit,
    onNavigateToSongVersions: (songId: String, type: TabType?) -> Unit,
    onNavigateBack: () -> Unit,
    onNavigateToSearch: (query: String, tagIds: Set<Int>) -> Unit,
    onNavigateToTab: (tabId: String) -> Unit,
    onNavigateToPlaylistEntry: (entryId: Int) -> Unit,
    /** Writes a tab for the song searched for, or null where there's no query to write one for */
    onNavigateToCreateTab: ((songQuery: String) -> Unit)? = null,
    onTypeToggled: (TabType) -> Unit = {},
    onSearchAllTypes: () -> Unit = {},
) {
    val lazyColumnState = rememberLazyListState()

    Column(
        modifier = Modifier
            .background(color = MaterialTheme.colorScheme.background)
    ) {
        TabsSearchBar(
            modifier = Modifier
                .fillMaxWidth()
                .padding(bottom = 8.dp),
            leadingIcon = { SearchBarBackButton(searchBar, onNavigateBack) },
            state = searchBar,
            onSearch = onNavigateToSearch,
            onNavigateToTab = onNavigateToTab,
            onNavigateToPlaylistEntry = onNavigateToPlaylistEntry,
        )

        state.selectedTypes?.let { selectedTypes ->
            TabTypeFilter(selectedTypes = selectedTypes, onTypeToggled = onTypeToggled)
        }

        if (state.isTagSearch) {
            TaggedSongs(
                state = state,
                onRemoveTag = { tag ->
                    val left = state.tags.mapTo(mutableSetOf()) { it.tagId } - tag.tagId
                    if (left.isEmpty() && state.query.isBlank()) onNavigateBack() else onNavigateToSearch(state.query, left)
                },
                onNavigateToTab = onNavigateToTab,
            )
            return@Column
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
            CenteredMessage {
                SearchErrorCard(error = error, onRetry = onRetry)
            }
        } else if (state.loadingState is LoadingState.Success && state.results.isEmpty()) {
            CenteredMessage {
                Column {
                    InfoCard(text = stringResource(id = R.string.message_no_search_results))
                    if (state.canSearchAllTypes) SearchAllTypesButton(onClick = onSearchAllTypes)
                    writeTab?.let { WriteTabRow(query = state.query, onClick = it) }
                }
            }
        } else {
            CenteredListWidth(contentPadding = navigationBarPadding()) { sides ->
                LazyColumn(verticalArrangement = Arrangement.spacedBy(4.dp), state = lazyColumnState, contentPadding = sides) {
                    items(items = state.results, key = { it.song.songId }) { result ->
                        SearchResultCard(result) {
                            onNavigateToSongVersions(result.song.songId, result.firstType)
                        }
                    }

                    // an item at the end for the progress indicator, with its height kept while nothing is loading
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

                    // a song may only have tabs of a kind that's off, which search leaves out without saying so
                    if (state.canSearchAllTypes) {
                        item { SearchAllTypesButton(onClick = onSearchAllTypes) }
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

    // Back goes home from here (or to the screen the search shortcut was used on), not to an earlier search; while the
    // search bar is open, Back is left to it, to close it
    BackHandler(enabled = !searchBar.expanded) {
        onNavigateBack()
    }
}

/** The user's songs with the tags they search by, which are chips that remove them */
@Composable
private fun TaggedSongs(state: SearchUiState, onRemoveTag: (SongTag) -> Unit, onNavigateToTab: (tabId: String) -> Unit) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        modifier = Modifier.readableWidth(ListMaxWidth).horizontalScroll(rememberScrollState()).padding(horizontal = 8.dp),
    ) {
        for (tag in state.tags) RemovableFilterChip(tag.name, onRemove = { onRemoveTag(tag) }, tagColor = tag.color)
        Text(stringResource(R.string.search_tagged_songs_only), style = MaterialTheme.typography.bodyMedium)
    }
    if (state.taggedTabs.isEmpty()) {
        if (state.loadingState is LoadingState.Success) CenteredMessage { InfoCard(text = stringResource(R.string.message_no_tagged_songs)) }
        return
    }
    CenteredListWidth(contentPadding = navigationBarPadding()) { sides ->
        LazyColumn(verticalArrangement = Arrangement.spacedBy(4.dp), contentPadding = sides) {
            items(items = state.taggedTabs, key = { it.tabId }) { tab ->
                SongListItem(song = tab, modifier = Modifier.clickable { onNavigateToTab(tab.tabId) })
            }
        }
    }
}

/** A message (or progress indicator) in the middle of the screen, in place of the results */
@Composable
internal fun CenteredMessage(content: @Composable () -> Unit) {
    Box(
        modifier = Modifier
            .fillMaxSize()
            .padding(all = 24.dp),
        contentAlignment = Alignment.Center
    ) {
        content()
    }
}

/** Why a page of results couldn't be loaded, with a button to try again */
@Composable
internal fun SearchErrorCard(error: LoadingState.Error, onRetry: () -> Unit) {
    ErrorCard(text = stringResource(error.message.stringRes())) {
        TextButton(onClick = onRetry) {
            Text(text = stringResource(id = R.string.generic_action_try_again))
        }
    }
}

/** Searches again without leaving out any kind of tab */
@Composable
private fun SearchAllTypesButton(onClick: () -> Unit) {
    OutlinedButton(onClick = onClick, modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp)) {
        Text(text = stringResource(id = R.string.action_search_all_types))
    }
}

/** Offers to write a tab for the song that was searched for, for when it isn't among the results */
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

/** Chips that pick which kinds of tab the results include */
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

/** A tab for the previews' results */
private val tabForPreview = Tab(tabId = "1", songId = "0", songName = "Long Time Ago", songGenre = "rock", artistName = "CoolGuyz", artistId = "1", versionsCount = 5, type = "Chords", version = 1, votes = 4, rating = 3.6, date = 1234, tonalityName = "C", difficulty = "expert", capo = 2, contributorUserName = "Joe Blow")

/** Three songs' search results, for the previews */
private val resultsForPreview = listOf(
    SongSearchResult(tabForPreview, mapOf(TabType.Chords to 6, TabType.Tabs to 3)),
    SongSearchResult(tabForPreview.copy(tabId = "2", songId = "1", artistName = "Other Band"), mapOf(TabType.Chords to 2)),
    SongSearchResult(tabForPreview.copy(tabId = "3", songId = "2", artistName = "Third Band"), mapOf(TabType.Tabs to 1)),
)

/** Preview of [SearchScreen] with results */
@Composable
@PhoneAndTabletPreviews
private fun SearchScreenPreview() {
    AppTheme {
        SearchScreen(
            state = SearchUiState(query = "my song", results = resultsForPreview, selectedTypes = setOf(TabType.Chords, TabType.Tabs)),
            searchBar = TabsSearchBarState(
                query = "my song",
                suggestions = SearchSuggestionsUiState(tabs = listOf(TabSuggestion(Tab("0"), entryId = null, playlistId = null))),
            ),
            onMoreSearchResultsNeeded = {},
            onRetry = {},
            onNavigateToSongVersions = { _, _ -> },
            onNavigateBack = {},
            onNavigateToSearch = { _, _ -> },
            onNavigateToTab = {},
            onNavigateToPlaylistEntry = {},
            onNavigateToCreateTab = {}
        )
    }
}

/** Preview of [SearchScreen] after a page of results failed to load */
@Composable
@Preview
private fun SearchScreenPreviewError() {
    AppTheme {
        SearchScreen(
            state = SearchUiState(query = "my song", results = resultsForPreview.take(1), loadingState = LoadingState.Error(Message.SearchUnexpectedError)),
            searchBar = TabsSearchBarState(query = "my song"),
            onMoreSearchResultsNeeded = {},
            onRetry = {},
            onNavigateToSongVersions = { _, _ -> },
            onNavigateBack = {},
            onNavigateToSearch = { _, _ -> },
            onNavigateToTab = {},
            onNavigateToPlaylistEntry = {},
        )
    }
}
