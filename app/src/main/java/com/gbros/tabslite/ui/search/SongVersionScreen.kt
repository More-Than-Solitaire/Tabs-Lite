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
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.Card
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.navigation.NavController
import androidx.navigation.NavGraphBuilder
import androidx.navigation.compose.composable
import androidx.navigation.toRoute
import androidx.lifecycle.MutableLiveData
import com.gbros.tabslite.LoadingState
import com.gbros.tabslite.R
import com.gbros.tabslite.appContainer
import com.gbros.tabslite.data.playlist.TabSuggestion
import com.gbros.tabslite.data.tab.Tab
import com.gbros.tabslite.ui.theme.AppTheme
import com.gbros.tabslite.view.ratingicon.RatingIcon
import com.gbros.tabslite.view.tabsearchbar.ITabSearchBarViewState
import com.gbros.tabslite.view.tabsearchbar.TabsSearchBar
import kotlinx.serialization.Serializable

/**
 * Every version of the song with this ID
 */
@Serializable
data class SongVersionRoute(val songId: String)

fun NavController.navigateToSongVersion(songId: String) {
    navigate(SongVersionRoute(songId))
}

fun NavGraphBuilder.songVersionScreen(
    onNavigateToTabByTabId: (String) -> Unit,
    onNavigateToTabByPlaylistEntryId: (Int) -> Unit,
    onNavigateToSearch: (String) -> Unit,
    onNavigateBack: () -> Unit
) {
    composable<SongVersionRoute> { navBackStackEntry ->
        val songId = navBackStackEntry.toRoute<SongVersionRoute>().songId
        val app = LocalContext.current.appContainer
        val viewModel = viewModel { SongVersionViewModel(songId, app.tabs) }
        val state by viewModel.state.collectAsStateWithLifecycle()

        SongVersionScreen(
            state = state,
            tabSearchBarViewState = viewModel.tabSearchBarViewModel,
            onTabSearchBarQueryChange = viewModel.tabSearchBarViewModel::onQueryChange,
            onNavigateToTabByTabId = onNavigateToTabByTabId,
            onNavigateBack = onNavigateBack,
            onNavigateToSearch = onNavigateToSearch,
            onNavigateToTabByPlaylistEntryId = onNavigateToTabByPlaylistEntryId
        )
    }
}

@Composable
fun SongVersionScreen(
    state: SongVersionUiState,
    tabSearchBarViewState: ITabSearchBarViewState,
    onTabSearchBarQueryChange: (newQuery: String) -> Unit,
    onNavigateToTabByTabId: (id: String) -> Unit,
    onNavigateBack: () -> Unit,
    onNavigateToSearch: (query: String) -> Unit,
    onNavigateToTabByPlaylistEntryId: (id: Int) -> Unit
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
            leadingIcon = {
                IconButton(onClick = onNavigateBack) {
                    Icon(Icons.AutoMirrored.Filled.ArrowBack, stringResource(id = R.string.generic_action_back))
                }
            },
            viewState = tabSearchBarViewState,
            onSearch = onNavigateToSearch,
            onQueryChange = onTabSearchBarQueryChange,
            onNavigateToTabById = onNavigateToTabByTabId,
            onNavigateToPlaylistEntryById = onNavigateToTabByPlaylistEntryId
        )

        LazyColumn {
            items(state.versions) { version ->
                SongVersionListItem(version = version) {
                    onNavigateToTabByTabId(version.tabId)
                }
            }
        }
    }

    BackHandler {
        onNavigateBack()
    }
}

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
            Text(
                text = stringResource(R.string.tab_version_number, version.version),
                style = MaterialTheme.typography.titleMedium,
                modifier = Modifier
                    .weight(1f)
            )
            RatingIcon(rating = version.rating)
            Row(
                horizontalArrangement = Arrangement.End,
                modifier = Modifier
                    .width(48.dp)
            ) {
                Text(
                    text = version.votes.toString(),
                    textAlign = TextAlign.Center,
                    modifier = Modifier
                        .padding(top = 1.dp)
                )
            }
        }
    }
}

@Composable @Preview
private fun SongVersionScreenPreview() {
    val searchBar = object : ITabSearchBarViewState {
        override val query = MutableLiveData("Long Time Ago")
        override val searchSuggestions = MutableLiveData(listOf<String>())
        override val tabSuggestions = MutableLiveData(listOf<TabSuggestion>())
        override val loadingState = MutableLiveData<LoadingState>(LoadingState.Success)
    }
    val version = Tab(tabId = "1", songId = "0", songName = "Long Time Ago", songGenre = "rock", artistName = "CoolGuyz", artistId = "1", versionsCount = 5, type = "Chords", version = 1, votes = 4, rating = 3.6, date = 1234, tonalityName = "C", difficulty = "expert", capo = 2, contributorUserName = "Joe Blow")

    AppTheme {
        SongVersionScreen(
            state = SongVersionUiState(songName = "Long Time Ago", versions = listOf(version, version.copy(tabId = "2", version = 2, votes = 2, rating = 4.5))),
            tabSearchBarViewState = searchBar,
            onTabSearchBarQueryChange = {},
            onNavigateToTabByTabId = {},
            onNavigateBack = {},
            onNavigateToSearch = {},
            onNavigateToTabByPlaylistEntryId = {},
        )
    }
}
