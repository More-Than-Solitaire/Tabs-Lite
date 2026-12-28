package com.gbros.tabslite.ui.search

import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.PressInteraction
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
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
import androidx.compose.material3.ripple
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.key.key
import com.gbros.tabslite.utilities.KeyboardFocus
import com.gbros.tabslite.utilities.LocalIsTv
import com.gbros.tabslite.utilities.OnKeyboardShortcut
import com.gbros.tabslite.utilities.SearchShortcut
import com.gbros.tabslite.utilities.handleShortcut
import com.gbros.tabslite.utilities.isSearchShortcut
import com.gbros.tabslite.utilities.modifiers
import com.gbros.tabslite.utilities.tvFieldKeys
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.res.vectorResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.gbros.tabslite.R
import com.gbros.tabslite.ui.common.BackButton
import com.gbros.tabslite.utilities.UsageMetrics
import com.gbros.tabslite.data.playlist.TabSuggestion
import com.gbros.tabslite.data.tab.Tab
import com.gbros.tabslite.ui.theme.AppTheme

/**
 * What a [TabsSearchBar] shows and what it tells its [TabSearchBarViewModel], passed through the
 * screens that have a search bar as one value
 */
class TabsSearchBarState(
    /** The text in the search field */
    val query: String,
    /** The tabs and searches suggested for [query] */
    val suggestions: SearchSuggestionsUiState = SearchSuggestionsUiState(),
    /** The user changed the text in the search field */
    val onQueryChange: (newQuery: String) -> Unit = {},
    /** Whether the bar is open, covering the screen with its suggestions */
    val expanded: Boolean = false,
    /** Opens or closes the bar */
    val onExpandedChange: (expanded: Boolean) -> Unit = {},
    /** Another screen is about to open from the bar, whose state is saved: closes it, so it isn't still open on coming back */
    val onLeave: () -> Unit = { onExpandedChange(false) },
)

/**
 * The search bar of [viewModel]. What the field shows is kept here, so typing never waits on the ViewModel; it takes
 * the ViewModel's text again when [queryRevision] changes (the ViewModel set the text itself).
 */
@Composable
fun rememberTabsSearchBarState(viewModel: TabSearchBarViewModel, queryRevision: Int = 0): TabsSearchBarState {
    var query by remember(queryRevision) { mutableStateOf(viewModel.query) }
    var expanded by rememberSaveable { mutableStateOf(false) }
    val suggestions by viewModel.suggestions.collectAsStateWithLifecycle()
    return TabsSearchBarState(
        query = query,
        suggestions = suggestions,
        onQueryChange = { query = it; viewModel.onQueryChange(it) },
        expanded = expanded,
        onExpandedChange = {
            if (it && !expanded) viewModel.onOpened()
            expanded = it
        },
    )
}

/** The back arrow in [searchBar], which closes the bar if it's open, and otherwise calls [onNavigateBack] */
@Composable
internal fun SearchBarBackButton(searchBar: TabsSearchBarState, onNavigateBack: () -> Unit) {
    BackButton(onClick = { if (searchBar.expanded) searchBar.onExpandedChange(false) else onNavigateBack() })
}

/**
 * The search bar at the top of the home, search and song version screens, which opens on suggestions as the user
 * types; Ctrl+F or Ctrl+K opens it, and Tab and the arrows only pass through it
 */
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
    val leave = { navigate: () -> Unit ->
        state.onLeave()
        navigate()
    }
    val query = state.query
    val suggestions = state.suggestions
    val expanded = state.expanded
    val inputFocusRequester = remember { FocusRequester() }

    // on a TV the text can't have focus until the user opens the search bar (see TvSearchButton)
    val isTv = LocalIsTv.current
    var opening by remember { mutableStateOf(false) }

    // Ctrl+F opens the search bar, here or (from a screen without one) once this screen is shown
    OnKeyboardShortcut { event ->
        handleShortcut(event, Unit.takeIf { isSearchShortcut(event.key, event.modifiers) }) {
            SearchShortcut.request()
            true
        }
    }
    // collected in one effect: keying an effect on the request would cancel it as soon as it's consumed
    val currentState by rememberUpdatedState(state)
    LaunchedEffect(Unit) {
        SearchShortcut.requested.collect { requested ->
            if (requested) {
                SearchShortcut.consume()
                withFrameNanos { }  // once the field is laid out
                if (isTv) {
                    opening = true
                } else {
                    inputFocusRequester.requestFocus()
                    currentState.onExpandedChange(true)  // which the focus doesn't if Tab had already put it there
                }
            }
        }
    }

    val keyboard = LocalSoftwareKeyboardController.current
    val tvButton = remember { FocusRequester() }
    val canFocusText = !isTv || expanded || opening
    if (isTv) {
        LaunchedEffect(opening) { if (opening) inputFocusRequester.requestFocus() }
        var wasExpanded by remember { mutableStateOf(false) }
        LaunchedEffect(expanded) {
            if (!expanded && wasExpanded) {
                // closed with Back: to the button that opened it, rather than the first one on the screen
                opening = false
                repeat(2) { withFrameNanos { } }  // once the button is back
                tvButton.requestFocus()
            }
            wasExpanded = expanded
        }
    }

    // a tap on the field when Tab had already focused it opens the bar too
    val fieldInteractions = remember { MutableInteractionSource() }
    LaunchedEffect(fieldInteractions) {
        fieldInteractions.interactions.collect { if (it is PressInteraction.Release) currentState.onExpandedChange(true) }
    }

    SearchBar(
        modifier = modifier,
        expanded = expanded,
        onExpandedChange = state.onExpandedChange,
        windowInsets = WindowInsets.safeDrawing,
        inputField = {
            Box(propagateMinConstraints = true) {
                SearchBarDefaults.InputField(
                    modifier = Modifier
                        .tvFieldKeys { keyboard?.show() }
                        .focusProperties { canFocus = canFocusText }
                        .focusRequester(inputFocusRequester),
                    query = query,
                    onQueryChange = {
                        state.onQueryChange(it)
                        if (!expanded) state.onExpandedChange(true)
                    },
                    onSearch = { q ->
                        if (q.isNotBlank()) {
                            UsageMetrics.searchSubmitted(UsageMetrics.SearchVia.TYPED)
                            leave { onSearch(q) }
                        } else if (!expanded) {
                            state.onExpandedChange(true)
                        }
                    },
                    expanded = expanded,
                    // the field asks to open whenever it gets the focus, which would cover the screen for someone
                    // tabbing past it
                    onExpandedChange = { if (isTv || !it || !KeyboardFocus.lastPressMovesFocus) state.onExpandedChange(it) },
                    interactionSource = fieldInteractions,
                    placeholder = {
                        Text(text = stringResource(id = R.string.app_action_search))
                    },
                    leadingIcon = { Box(modifier = Modifier.focusProperties { canFocus = !isTv }) { leadingIcon() } },
                    trailingIcon = {
                        IconButton(
                            onClick = {
                                state.onQueryChange("")
                                inputFocusRequester.requestFocus()
                            },
                            modifier = Modifier.focusProperties { canFocus = canFocusText },
                        ) {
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
                if (!canFocusText) TvSearchButton(tvButton) { opening = true }
            }
        },
        content = {
            LazyColumn(verticalArrangement = Arrangement.spacedBy(2.dp)) {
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
                                    leave { onNavigateToPlaylistEntry(entryId) }
                                } else {
                                    leave { onNavigateToTab(suggestedTab.tab.tabId) }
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
                                leave { onSearch(searchSuggestion) }
                            }
                        }
                    }
                }
            }
        }
    )
}

/**
 * On a TV, a button over the closed search bar that opens it. Focusing the text field opens the bar and the
 * keyboard, which isn't wanted on the way to another button, so the field can't have focus until this is pressed.
 */
@Composable
private fun BoxScope.TvSearchButton(focusRequester: FocusRequester, onClick: () -> Unit) {
    val description = stringResource(R.string.app_action_search)
    Box(
        modifier = Modifier
            .matchParentSize()
            .clip(CircleShape)
            .focusRequester(focusRequester)
            .clickable(interactionSource = null, indication = ripple(), role = Role.Button, onClick = onClick)
            .semantics { contentDescription = description },
    )
}

/** Preview of [TabsSearchBar] with suggestions */
@Composable @Preview
fun TabsSearchBarPreview() {
    AppTheme {
        TabsSearchBar(
            state = TabsSearchBarState(
                query = "Test query",
                suggestions = SearchSuggestionsUiState(
                    tabs = listOf(TabSuggestion(Tab("0"), entryId = null, playlistId = null)),
                    searches = listOf("suggestion1", "suggestion 2"),
                ),
            ),
            onSearch = {},
            onNavigateToTab = {},
            onNavigateToPlaylistEntry = {},
        )
    }
}
