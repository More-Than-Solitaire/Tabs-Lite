package com.gbros.tabslite.ui.search

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.focusable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.Card
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SecondaryScrollableTabRow
import androidx.compose.material3.Tab
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.navigation.NavController
import androidx.navigation.NavGraphBuilder
import androidx.navigation.compose.composable
import androidx.navigation.toRoute
import com.gbros.tabslite.LoadingState
import com.gbros.tabslite.R
import com.gbros.tabslite.appContainer
import com.gbros.tabslite.data.tab.Tab
import com.gbros.tabslite.data.tab.TabType
import com.gbros.tabslite.ui.theme.AppTheme
import com.gbros.tabslite.ui.common.TabListDetail
import com.gbros.tabslite.ui.common.TabPane
import com.gbros.tabslite.ui.common.TabTarget
import com.gbros.tabslite.utilities.UsageMetrics.TabSource
import com.gbros.tabslite.ui.common.CenteredListWidth
import com.gbros.tabslite.ui.common.InfoCard
import com.gbros.tabslite.ui.common.navigationBarPadding
import com.gbros.tabslite.ui.common.label
import kotlinx.serialization.Serializable

/**
 * Every version of the song with [songId], showing first the [TabType] named [type] (or the song's first type, if
 * it's null or the song has none of that type)
 */
@Serializable
data class SongVersionRoute(val songId: String, val type: String? = null)

/** Opens every version of the song with [songId], showing [type] first if given */
fun NavController.navigateToSongVersion(songId: String, type: TabType? = null) {
    navigate(SongVersionRoute(songId, type?.name))
}

/** Registers the song versions' destination */
fun NavGraphBuilder.songVersionScreen(
    onNavigateToTabByTabId: (String) -> Unit,
    onNavigateToTabByPlaylistEntryId: (Int) -> Unit,
    onNavigateToSearch: (String) -> Unit,
    onNavigateBack: () -> Unit,
    /** Shows a tab beside the versions on a wide window */
    tabPane: TabPane? = null,
) {
    composable<SongVersionRoute> { navBackStackEntry ->
        val route = navBackStackEntry.toRoute<SongVersionRoute>()
        val app = LocalContext.current.appContainer
        val viewModel = viewModel {
            SongVersionViewModel(route.songId, app.tabs, app.account, TabType.entries.firstOrNull { it.name == route.type })
        }
        SongVersionDestination(
            viewModel = viewModel,
            tabPane = tabPane,
            onNavigateToTabByTabId = onNavigateToTabByTabId,
            onNavigateToTabByPlaylistEntryId = onNavigateToTabByPlaylistEntryId,
            onNavigateToSearch = onNavigateToSearch,
            onNavigateBack = onNavigateBack,
        )
    }
}

/** The song versions destination: [SongVersionScreen] with [viewModel]'s state, and the search field's text */
@Composable
internal fun SongVersionDestination(
    viewModel: SongVersionViewModel,
    tabPane: TabPane?,
    onNavigateToTabByTabId: (String) -> Unit,
    onNavigateToTabByPlaylistEntryId: (Int) -> Unit,
    onNavigateToSearch: (String) -> Unit,
    onNavigateBack: () -> Unit,
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    // the search field takes the ViewModel's text again when the ViewModel sets it (the song's name, once it's known)
    val searchBar = rememberTabsSearchBarState(viewModel.tabSearchBarViewModel, queryRevision = state.searchQueryRevision)
    TabListDetail(tabPane) { openTab ->
        SongVersionScreen(
            state = state,
            searchBar = searchBar,
            onTypeSelected = viewModel::onTypeSelected,
            onRetry = viewModel::onRetry,
            onNavigateToTab = { id -> openTab(TabTarget.Tab(id, TabSource.SEARCH)) { onNavigateToTabByTabId(id) } },
            onNavigateBack = onNavigateBack,
            onNavigateToSearch = onNavigateToSearch,
            onNavigateToPlaylistEntry = { id -> openTab(TabTarget.PlaylistEntry(id, TabSource.SEARCH)) { onNavigateToTabByPlaylistEntryId(id) } },
        )
    }
}

/** A song's versions of the selected type, most voted first, with tabs to switch type if it has more than one */
@Composable
fun SongVersionScreen(
    state: SongVersionUiState,
    searchBar: TabsSearchBarState,
    onTypeSelected: (TabType) -> Unit,
    onRetry: () -> Unit,
    onNavigateToTab: (tabId: String) -> Unit,
    onNavigateBack: () -> Unit,
    onNavigateToSearch: (query: String) -> Unit,
    onNavigateToPlaylistEntry: (entryId: Int) -> Unit
) {
    Column(
        modifier = Modifier
            .fillMaxHeight()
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

        // only worth choosing between types if the song has more than one
        if (state.typeCounts.size > 1) {
            val types = state.typeCounts.keys.toList()
            SecondaryScrollableTabRow(
                selectedTabIndex = types.indexOf(state.selectedType).coerceAtLeast(0),
                edgePadding = 8.dp,
                containerColor = MaterialTheme.colorScheme.background,
                modifier = Modifier.padding(bottom = 4.dp),
            ) {
                for (type in types) {
                    Tab(
                        selected = type == state.selectedType,
                        onClick = { onTypeSelected(type) },
                        text = { Text(stringResource(R.string.song_versions_type_tab, type.label(), state.typeCounts.getValue(type))) },
                    )
                }
            }
        }

        val loadingState = state.loadingState
        if (state.versions.isNotEmpty()) {
            // after an error, versions already on the device are still listed
            CenteredListWidth(contentPadding = navigationBarPadding()) { sides ->
                LazyColumn(contentPadding = sides) {
                    items(state.versions, key = { it.tabId }) { version ->
                        SongVersionListItem(version = version) {
                            onNavigateToTab(version.tabId)
                        }
                    }
                }
            }
        } else {
            CenteredMessage {
                when (loadingState) {
                    is LoadingState.Error -> SearchErrorCard(error = loadingState, onRetry = onRetry)
                    is LoadingState.Success -> InfoCard(text = stringResource(R.string.message_no_search_results))
                    else -> CircularProgressIndicator()
                }
            }
        }
    }

    // while the search bar is open, Back is left to it, to close it
    BackHandler(enabled = !searchBar.expanded) {
        onNavigateBack()
    }
}

/** One version: its number and part, what sets it apart, its rating and its number of votes */
@Composable
private fun SongVersionListItem(version: Tab, onClick: () -> Unit) {
    Card(
        modifier = Modifier
            .clickable(onClick = onClick)
            .focusable()
            .fillMaxWidth()
            .padding(vertical = 2.dp)
    ) {
        Row(
            modifier = Modifier
                .padding(all = 5.dp)
        ) {
            Column(modifier = Modifier.weight(1f)) {
                val title = stringResource(R.string.tab_version_number, version.version)
                Text(
                    text = if (version.part.isBlank()) title else "$title · ${version.part}",
                    style = MaterialTheme.typography.titleMedium,
                )
                val details = versionDetails(version)
                if (details.isNotBlank()) {
                    Text(
                        text = details,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
            val rating = ratingDescription(version)
            Row(modifier = Modifier.clearAndSetSemantics { contentDescription = rating }) {
                RatingIcon(rating = version.rating)
                Row(
                    horizontalArrangement = Arrangement.End,
                    modifier = Modifier
                        .widthIn(min = 48.dp)
                ) {
                    Text(
                        text = version.votes.toString(),
                        maxLines = 1,
                        textAlign = TextAlign.Center,
                        modifier = Modifier
                            .padding(top = 1.dp)
                    )
                }
            }
        }
    }
}

/** What a screen reader says for a version's stars and number of votes */
@Composable
private fun ratingDescription(version: Tab): String {
    if (version.votes == 0) return stringResource(R.string.tab_not_rated)
    val rating = String.format(LocalConfiguration.current.locales[0], "%.1f", version.rating)
    val votes = pluralStringResource(R.plurals.tab_votes, version.votes, version.votes)
    return stringResource(R.string.tab_rating_description, rating, votes)
}

/** What tells this version apart from the others: whichever of its capo, key and difficulty it has */
@Composable
private fun versionDetails(version: Tab): String = listOfNotNull(
    if (version.capo > 0) stringResource(R.string.song_version_capo, version.capo) else null,
    version.tonalityName.ifBlank { null },
    version.difficulty.ifBlank { null }?.replaceFirstChar { it.uppercase() },
).joinToString(" · ")

/** Preview of [SongVersionScreen] with two types of versions */
@Composable @Preview
private fun SongVersionScreenPreview() {
    val version = Tab(tabId = "1", songId = "0", songName = "Long Time Ago", songGenre = "rock", artistName = "CoolGuyz", artistId = "1", versionsCount = 5, type = "Chords", version = 1, votes = 4, rating = 3.6, date = 1234, tonalityName = "C", difficulty = "expert", capo = 2, contributorUserName = "Joe Blow")

    AppTheme {
        SongVersionScreen(
            state = SongVersionUiState(
                songName = "Long Time Ago",
                typeCounts = mapOf(TabType.Chords to 2, TabType.Tabs to 1),
                selectedType = TabType.Chords,
                versions = listOf(version, version.copy(tabId = "2", version = 2, votes = 2, rating = 4.5, capo = 0, part = "Intro")),
            ),
            searchBar = TabsSearchBarState(query = "Long Time Ago"),
            onTypeSelected = {},
            onRetry = {},
            onNavigateToTab = {},
            onNavigateBack = {},
            onNavigateToSearch = {},
            onNavigateToPlaylistEntry = {},
        )
    }
}
