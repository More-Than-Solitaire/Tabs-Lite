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
import androidx.compose.foundation.lazy.rememberLazyListState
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
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.ripple
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import com.gbros.tabslite.utilities.LocalIsTv
import com.gbros.tabslite.utilities.tvFieldKeys
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.res.vectorResource
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import com.gbros.tabslite.R
import com.gbros.tabslite.utilities.UsageMetrics
import com.gbros.tabslite.data.playlist.TabSuggestion
import com.gbros.tabslite.data.tab.Tab
import com.gbros.tabslite.ui.common.NotificationAccessDialog
import com.gbros.tabslite.ui.theme.AppTheme

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun TabsSearchBar(
    modifier: Modifier = Modifier,
    leadingIcon: @Composable () -> Unit = { Icon(
        imageVector = ImageVector.vectorResource(id = R.drawable.ic_launcher_foreground),
        contentDescription = null,
        tint = MaterialTheme.colorScheme.onSurfaceVariant
    )},
    query: String,
    suggestions: SearchSuggestionsUiState,
    onQueryChange: (newQuery: String) -> Unit,
    onSearch: (query: String) -> Unit,
    onTurnOnNowPlaying: () -> Unit,
    onDismissNowPlayingBanner: () -> Unit,
    onNavigateToTabById: ((tabId: String) -> Unit)? = null,
    onNavigateToPlaylistEntryById: ((playlistEntryId: Int) -> Unit)? = null
) {
    var askForAccess by remember { mutableStateOf(false) }
    var active by remember { mutableStateOf(false) }
    val lazyColumnState = rememberLazyListState()
    val focusRequester = remember { FocusRequester() }
    val inputFocusRequester = remember { FocusRequester() }

    val onActiveChange = {expanded: Boolean -> active = expanded}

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

    // on a TV the text can't have focus until the user opens the search bar (see TvSearchButton)
    val isTv = LocalIsTv.current
    val keyboard = LocalSoftwareKeyboardController.current
    var opening by remember { mutableStateOf(false) }
    val tvButton = remember { FocusRequester() }
    val canFocusText = !isTv || active || opening
    if (isTv) {
        LaunchedEffect(opening) { if (opening) inputFocusRequester.requestFocus() }
        var wasActive by remember { mutableStateOf(false) }
        LaunchedEffect(active) {
            if (!active && wasActive) {
                // closed with Back: to the button that opened it, rather than the first one on the screen
                opening = false
                repeat(2) { withFrameNanos { } }  // once the button is back
                tvButton.requestFocus()
            }
            wasActive = active
        }
    }

    SearchBar(
        modifier = modifier.focusRequester(focusRequester),
        expanded = active,
        onExpandedChange = onActiveChange,
        windowInsets = WindowInsets.safeDrawing,
        inputField = {
            Box(propagateMinConstraints = true) {
                SearchBarDefaults.InputField(
                    modifier = Modifier
                        .tvFieldKeys { keyboard?.show() }
                        .focusProperties { canFocus = canFocusText }
                        .focusRequester(inputFocusRequester),
                    query = query,
                    onQueryChange = onQueryChange,
                    onSearch = { q ->
                        if (q.isNotBlank()) {
                            UsageMetrics.searchSubmitted(UsageMetrics.SearchVia.TYPED)
                            onSearch(q)
                        }
                    },
                    expanded = active,
                    onExpandedChange = onActiveChange,
                    enabled = true,
                    placeholder = {
                        Text(text = stringResource(id = R.string.app_action_search))
                    },
                    leadingIcon = { Box(modifier = Modifier.focusProperties { canFocus = !isTv }) { leadingIcon() } },
                    trailingIcon = {
                        IconButton(
                            onClick = {
                                onQueryChange("")
                                focusRequester.requestFocus()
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
            LazyColumn(verticalArrangement = Arrangement.spacedBy(2.dp), state = lazyColumnState, modifier = Modifier.weight(1f)) {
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
                                val entryId = suggestedTab.entryId
                                UsageMetrics.searchTabSuggestionOpened(suggestedTab.playlistId)
                                when {
                                    entryId != null && entryId > 0 && (suggestedTab.playlistId ?: 0) > 0 && onNavigateToPlaylistEntryById != null -> onNavigateToPlaylistEntryById(entryId)
                                    onNavigateToTabById != null -> onNavigateToTabById(suggestedTab.tab.tabId)
                                    else -> onSearch(suggestedTab.tab.songName)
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
                    onTurnOn = { if (suggestions.nowPlayingNeedsAccess) askForAccess = true else onTurnOnNowPlaying() },
                    onDismiss = onDismissNowPlayingBanner,
                    // just above the keyboard, or the navigation bar while the keyboard is closed. The search bar
                    // marks those insets as used without padding its content for them, so read their raw size
                    modifier = Modifier.padding(bottom = WindowInsets.safeDrawing.only(WindowInsetsSides.Bottom).asPaddingValues().calculateBottomPadding()),
                )
            }
            if (askForAccess) {
                NotificationAccessDialog(
                    onContinue = {
                        askForAccess = false
                        onTurnOnNowPlaying()
                    },
                    onDismiss = { askForAccess = false },
                )
            }
        }
    )
}

/**
 * On a TV, a button over the closed search bar that opens it. The text field would open the bar
 * and the on-screen keyboard as soon as it has focus, which on the way to another button isn't wanted,
 * so it can't have focus until this is pressed. Nor can the bar's icons, which the text field keeps the
 * D-pad from leaving: the remote has its own Back button, and the home screen's Settings opens the same
 * dialog as its icon.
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

@Composable @Preview
fun TabsSearchBarPreview() {
    AppTheme {
        TabsSearchBar(
            query = "Test query",
            suggestions = SearchSuggestionsUiState(
                tabs = listOf(TabSuggestion(Tab("0"), entryId = null, playlistId = null)),
                searches = listOf("suggestion1", "suggestion 2"),
                nowPlaying = listOf("Test query song"),
                offerNowPlaying = true,
            ),
            leadingIcon = { Icon(
                imageVector = ImageVector.vectorResource(id = R.drawable.ic_launcher_foreground),
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSurfaceVariant
            )},
            onQueryChange = {},
            onSearch = {},
            onTurnOnNowPlaying = {},
            onDismissNowPlayingBanner = {},
            onNavigateToTabById = {},
            onNavigateToPlaylistEntryById = {}
        )
    }
}