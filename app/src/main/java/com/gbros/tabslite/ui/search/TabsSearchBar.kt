package com.gbros.tabslite.ui.search

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Clear
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SearchBar
import androidx.compose.material3.SearchBarDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.key.key
import com.gbros.tabslite.utilities.OnKeyboardShortcut
import com.gbros.tabslite.utilities.SearchShortcut
import com.gbros.tabslite.utilities.handleShortcut
import com.gbros.tabslite.utilities.isSearchShortcut
import com.gbros.tabslite.utilities.modifiers
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.res.vectorResource
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.gbros.tabslite.R
import com.gbros.tabslite.utilities.UsageMetrics
import com.gbros.tabslite.data.playlist.TabSuggestion
import com.gbros.tabslite.data.tab.Tab
import com.gbros.tabslite.ui.common.NotificationAccessDialog
import com.gbros.tabslite.ui.theme.AppTheme

/**
 * What a [TabsSearchBar] shows and what it tells its [TabSearchBarViewModel], passed through the
 * screens that have a search bar as one value
 */
class TabsSearchBarState(
    val query: String,
    val suggestions: SearchSuggestionsUiState = SearchSuggestionsUiState(),
    val onQueryChange: (newQuery: String) -> Unit = {},
    val onTurnOnNowPlaying: () -> Unit = {},
    val onDismissNowPlayingBanner: () -> Unit = {},
)

/**
 * The search bar of [viewModel]. What the field shows is kept here, so typing never waits on the
 * ViewModel; it takes the ViewModel's text again when [queryRevision] changes (the ViewModel set the
 * text itself).
 */
@Composable
fun rememberTabsSearchBarState(viewModel: TabSearchBarViewModel, queryRevision: Int = 0): TabsSearchBarState {
    var query by remember(queryRevision) { mutableStateOf(viewModel.query) }
    val suggestions by viewModel.suggestions.collectAsStateWithLifecycle()
    return TabsSearchBarState(
        query = query,
        suggestions = suggestions,
        onQueryChange = { query = it; viewModel.onQueryChange(it) },
        onTurnOnNowPlaying = viewModel::onTurnOnNowPlaying,
        onDismissNowPlayingBanner = viewModel::onDismissNowPlayingBanner,
    )
}

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun TabsSearchBar(
    modifier: Modifier = Modifier,
    leadingIcon: @Composable () -> Unit = { Icon(
        imageVector = ImageVector.vectorResource(id = R.drawable.ic_launcher_foreground),
        contentDescription = null,
        tint = MaterialTheme.colorScheme.onSurfaceVariant
    )},
    state: TabsSearchBarState,
    onSearch: (query: String) -> Unit,
    onNavigateToTab: (tabId: String) -> Unit,
    onNavigateToPlaylistEntry: (entryId: Int) -> Unit,
) {
    val query = state.query
    val suggestions = state.suggestions
    var askForAccess by remember { mutableStateOf(false) }
    var expanded by remember { mutableStateOf(false) }
    val inputFocusRequester = remember { FocusRequester() }

    // Ctrl+F opens the search bar, here or (from a screen without one) once this screen is shown
    OnKeyboardShortcut { event ->
        handleShortcut(event, Unit.takeIf { isSearchShortcut(event.key, event.modifiers) }) {
            SearchShortcut.request()
            true
        }
    }
    // collected in one effect: keying an effect on the request would cancel it as soon as it's consumed
    LaunchedEffect(Unit) {
        SearchShortcut.requested.collect { requested ->
            if (requested) {
                SearchShortcut.consume()
                // focusing the field opens the search bar, as tapping it does
                withFrameNanos { }  // once the field is laid out
                inputFocusRequester.requestFocus()
            }
        }
    }

    SearchBar(
        modifier = modifier,
        expanded = expanded,
        onExpandedChange = { expanded = it },
        windowInsets = WindowInsets.safeDrawing,
        inputField = {
            SearchBarDefaults.InputField(
                modifier = Modifier.focusRequester(inputFocusRequester),
                query = query,
                onQueryChange = state.onQueryChange,
                onSearch = { q ->
                    if (q.isNotBlank()) {
                        UsageMetrics.searchSubmitted(UsageMetrics.SearchVia.TYPED)
                        onSearch(q)
                    }
                },
                expanded = expanded,
                onExpandedChange = { expanded = it },
                placeholder = {
                    Text(text = stringResource(id = R.string.app_action_search))
                },
                leadingIcon = leadingIcon,
                trailingIcon = {
                    IconButton(onClick = {
                        state.onQueryChange("")
                        inputFocusRequester.requestFocus()
                    }) {
                        if (query.isNotEmpty()) {
                            Icon(Icons.Filled.Clear, stringResource(R.string.generic_action_clear))
                        } else {
                            Icon(
                                imageVector = Icons.Default.Search,
                                contentDescription = stringResource(id = R.string.app_action_description_search)
                            )
                        }
                    }
                }
            )
        },
        content = {
            LazyColumn(verticalArrangement = Arrangement.spacedBy(2.dp), modifier = Modifier.weight(1f)) {
                items(items = suggestions.nowPlaying) { nowPlayingSuggestion ->
                    NowPlayingSuggestion(
                        suggestionText = nowPlayingSuggestion,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        UsageMetrics.searchSubmitted(UsageMetrics.SearchVia.NOW_PLAYING)
                        onSearch(nowPlayingSuggestion)
                    }
                }
                if (query.isNotBlank()) {
                    items(items = suggestions.tabs) { suggestedTab ->
                        SuggestedTab(
                            modifier = Modifier
                                .fillMaxWidth(),
                            suggestion = suggestedTab,
                            onClick = {
                                UsageMetrics.searchTabSuggestionOpened(suggestedTab.playlistId)
                                // from one of the user's playlists it opens as that entry, with the
                                // playlist's next and previous songs
                                val entryId = suggestedTab.entryId
                                if (entryId != null && suggestedTab.isInUserPlaylist) {
                                    onNavigateToPlaylistEntry(entryId)
                                } else {
                                    onNavigateToTab(suggestedTab.tab.tabId)
                                }
                            }
                        )
                    }
                    items(items = suggestions.searches) { searchSuggestion ->
                        SearchSuggestion(
                            suggestionText = searchSuggestion,
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            if (searchSuggestion.isNotBlank()) {
                                UsageMetrics.searchSubmitted(UsageMetrics.SearchVia.SUGGESTION)
                                onSearch(searchSuggestion)
                            }
                        }
                    }
                }
            }
            if (suggestions.offerNowPlaying) {
                NowPlayingBanner(
                    onTurnOn = { if (suggestions.nowPlayingNeedsAccess) askForAccess = true else state.onTurnOnNowPlaying() },
                    onDismiss = state.onDismissNowPlayingBanner,
                    // just above the keyboard, or the navigation bar while the keyboard is closed. The search bar
                    // marks those insets as used without padding its content for them, so read their raw size
                    modifier = Modifier.padding(bottom = WindowInsets.safeDrawing.only(WindowInsetsSides.Bottom).asPaddingValues().calculateBottomPadding()),
                )
            }
            if (askForAccess) {
                NotificationAccessDialog(
                    onContinue = {
                        askForAccess = false
                        state.onTurnOnNowPlaying()
                    },
                    onDismiss = { askForAccess = false },
                )
            }
        }
    )
}

@Composable @Preview
fun TabsSearchBarPreview() {
    AppTheme {
        TabsSearchBar(
            state = TabsSearchBarState(
                query = "Test query",
                suggestions = SearchSuggestionsUiState(
                    tabs = listOf(TabSuggestion(Tab("0"), entryId = null, playlistId = null)),
                    searches = listOf("suggestion1", "suggestion 2"),
                    nowPlaying = listOf("Test query song"),
                    offerNowPlaying = true,
                ),
            ),
            onSearch = {},
            onNavigateToTab = {},
            onNavigateToPlaylistEntry = {},
        )
    }
}
