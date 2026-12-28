package com.gbros.tabslite.ui.search

import com.gbros.tabslite.data.history.Recent
import com.gbros.tabslite.data.search.SearchDefinition
import com.gbros.tabslite.ui.common.ManageTagsDialog
import com.gbros.tabslite.ui.common.FilterRowAction
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.PressInteraction
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.foundation.text.input.clearText
import androidx.compose.foundation.text.input.rememberTextFieldState
import androidx.compose.foundation.text.input.setTextAndPlaceCursorAtEnd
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
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.snapshotFlow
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
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.gbros.tabslite.R
import com.gbros.tabslite.data.tab.TabType
import com.gbros.tabslite.ui.common.BackButton
import com.gbros.tabslite.ui.common.FilterRow
import com.gbros.tabslite.ui.common.FilterRowGroup
import com.gbros.tabslite.ui.common.FilterRowValue
import com.gbros.tabslite.ui.common.label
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
    /** The kinds of tab searches look for */
    val kinds: Set<TabType> = TabType.DEFAULT_SEARCH_TYPES,
    /** Adds a kind of tab to the ones searches look for, or leaves it out */
    val onKindToggled: (kind: TabType) -> Unit = {},
    /** The user's tags, to search only the songs with the picked ones */
    val tags: SearchTagsUiState = SearchTagsUiState(),
    /** Picks a tag, or unpicks it */
    val onTagToggled: (tagId: Int) -> Unit = {},
    /** Whether only the tabs opened or played on this device are searched, or null for any tab */
    val recent: Recent? = null,
    /** Searches only the tabs that were opened or played, or any again */
    val onRecentToggled: (Recent) -> Unit = {},
    /** Whether any tab was opened, without which there's nothing to pick [recent] for */
    val hasPlayHistory: Boolean = false,
    /** Another screen is about to open from the bar, whose state is saved: closes it, so it isn't still open on coming back */
    val onLeave: () -> Unit = { onExpandedChange(false) },
) {
    /** Whether only this device's songs are searched, for which nothing needs to be typed */
    val isLocal: Boolean get() = tags.picked.isNotEmpty() || recent != null

    /** What searching for [query] with what's picked looks for */
    fun definition(query: String) = SearchDefinition(query, tagIds = tags.picked, recent = recent)
}

/**
 * The search bar of [viewModel]. What the field shows is kept here, so typing never waits on the ViewModel; it takes
 * the ViewModel's text again when [queryRevision] changes (the ViewModel set the text itself).
 */
@Composable
fun rememberTabsSearchBarState(viewModel: TabSearchBarViewModel, queryRevision: Int = 0): TabsSearchBarState {
    val revision by viewModel.revision.collectAsStateWithLifecycle()
    var query by remember(queryRevision, revision) { mutableStateOf(viewModel.query) }
    var expanded by rememberSaveable { mutableStateOf(false) }
    val suggestions by viewModel.suggestions.collectAsStateWithLifecycle()
    val kinds by viewModel.kinds.collectAsStateWithLifecycle()
    val tags by viewModel.searchTags.collectAsStateWithLifecycle()
    val recent by viewModel.recent.collectAsStateWithLifecycle()
    val hasPlayHistory by viewModel.hasPlayHistory.collectAsStateWithLifecycle()
    return TabsSearchBarState(
        query = query,
        suggestions = suggestions,
        onQueryChange = { query = it; viewModel.onQueryChange(it) },
        expanded = expanded,
        onExpandedChange = {
            if (it && !expanded) viewModel.onOpened()
            expanded = it
        },
        kinds = kinds,
        onKindToggled = viewModel::onKindToggled,
        tags = tags,
        onTagToggled = viewModel::onTagToggled,
        recent = recent,
        onRecentToggled = viewModel::onRecentToggled,
        hasPlayHistory = hasPlayHistory,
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
    onSearch: (SearchDefinition) -> Unit,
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
    val field = rememberFieldState(state)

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
        // not the bottom, which the bar would use up without leaving room for the keyboard: the filter row does
        windowInsets = WindowInsets.safeDrawing.only(WindowInsetsSides.Top + WindowInsetsSides.Horizontal),
        inputField = {
            Box(propagateMinConstraints = true) {
                SearchBarDefaults.InputField(
                    modifier = Modifier
                        .tvFieldKeys { keyboard?.show() }
                        .focusProperties { canFocus = canFocusText }
                        .focusRequester(inputFocusRequester),
                    state = field,
                    onSearch = { q ->
                        if (q.isNotBlank() || (expanded && currentState.isLocal)) {
                            UsageMetrics.searchSubmitted(UsageMetrics.SearchVia.TYPED)
                            leave { onSearch(currentState.definition(q)) }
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
                                field.clearText()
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
            LazyColumn(verticalArrangement = Arrangement.spacedBy(2.dp), modifier = Modifier.weight(1f)) {
                if (query.isNotBlank() || state.isLocal) {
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
                                leave { onSearch(SearchDefinition(searchSuggestion)) }
                            }
                        }
                    }
                }
            }
            // a TV's keyboard covers the row, and the remote would have to pass it to get to the suggestions
            if (!isTv) SearchFilterRow(state, field)
        }
    )
}

/**
 * The search field's text and cursor, which follow [state]'s query when the screen changes it, and tell it what the user types.
 * Typing in a closed bar opens it.
 */
@Composable
private fun rememberFieldState(state: TabsSearchBarState): TextFieldState {
    val field = rememberTextFieldState(state.query)
    val current by rememberUpdatedState(state)
    // the text the field and the screen agreed on last, to tell which of them changed
    val known = remember { mutableStateOf(state.query) }
    SideEffect {
        if (state.query != known.value) {
            known.value = state.query
            if (field.text.toString() != state.query) field.setTextAndPlaceCursorAtEnd(state.query)
        }
    }
    LaunchedEffect(field) {
        snapshotFlow { field.text.toString() }.collect { text ->
            if (text == known.value) return@collect
            known.value = text
            current.onQueryChange(text)
            if (!current.expanded) current.onExpandedChange(true)
        }
    }
    return field
}

/** The row above the keyboard while searching: the user's tags, the kinds of tab to look for, and buttons that type search syntax into [field] */
@Composable
private fun SearchFilterRow(state: TabsSearchBarState, field: TextFieldState) {
    var managingTags by rememberSaveable { mutableStateOf(false) }
    if (managingTags) ManageTagsDialog(onDismiss = { managingTags = false })
    val tags = FilterRowGroup(
        label = stringResource(R.string.title_tags),
        values = state.tags.tags.map { item ->
            FilterRowValue(
                label = stringResource(R.string.filter_value_with_count, item.tag.name, item.songCount),
                picked = item.picked,
                onClick = { state.onTagToggled(item.tag.tagId) },
                color = item.tag.color,
                key = item.tag.tagId,
            )
        },
        action = FilterRowAction(stringResource(R.string.action_manage_tags), onClick = { managingTags = true }),
    )
    val recent = FilterRowGroup(
        label = stringResource(R.string.filter_recent),
        values = Recent.entries.map { value -> FilterRowValue(value.label(), picked = value == state.recent, onClick = { state.onRecentToggled(value) }) },
    )
    val kinds = FilterRowGroup(
        label = stringResource(R.string.filter_kind),
        values = TabType.entries.map { kind -> FilterRowValue(kind.label(), picked = kind in state.kinds, onClick = { state.onKindToggled(kind) }) },
        isActive = state.kinds != TabType.DEFAULT_SEARCH_TYPES,
    )
    FilterRow(
        // a tag was put on one version and one version was played, so every kind of tab is found then
        groups = listOfNotNull(tags.takeIf { it.values.isNotEmpty() }, recent.takeIf { state.hasPlayHistory || it.isActive }, kinds.takeUnless { state.isLocal }),
        onTextButton = { button ->
            UsageMetrics.searchTextButtonUsed("search", button.metricName)
            val typed = button.type(field.text.toString(), field.selection.start, field.selection.end)
            field.edit {
                replace(0, length, typed.text)
                selection = TextRange(typed.cursor)
            }
        },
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
