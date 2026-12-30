package com.gbros.tabslite.ui.search

import com.gbros.tabslite.data.search.SearchDefinition
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.navigation.NavController
import androidx.navigation.NavGraphBuilder
import com.gbros.tabslite.ui.common.opaqueScreen
import com.gbros.tabslite.ui.common.PhoneAndTabletPreviews
import com.gbros.tabslite.ui.theme.AppTheme
import com.gbros.tabslite.utilities.SearchShortcut
import com.gbros.tabslite.appContainer
import kotlinx.serialization.Serializable

/** The open search bar, from the search shortcut on a screen without one; that screen stays open under it */
@Serializable
data object QuickSearchRoute

/** Opens the search bar over the screen that's showing */
fun NavController.navigateToQuickSearch() {
    SearchShortcut.request()  // focuses the bar
    navigate(QuickSearchRoute)
}

/** Registers the destination of the search bar opened over another screen; closing it calls [onNavigateBack] */
fun NavGraphBuilder.quickSearchScreen(
    onNavigateToSearch: (SearchDefinition) -> Unit,
    onNavigateToTabByTabId: (tabId: String) -> Unit,
    onNavigateToPlaylistEntryByEntryId: (playlistEntryId: Int) -> Unit,
    onNavigateBack: () -> Unit,
) {
    opaqueScreen<QuickSearchRoute> {
        val app = LocalContext.current.appContainer
        val searchBar = viewModel { QuickSearchViewModel(app.tabs, app.tags, app.localSearch, app.settings) }.tabSearchBarViewModel
        var query by remember { mutableStateOf(searchBar.query) }
        val suggestions by searchBar.suggestions.collectAsStateWithLifecycle()
        val kinds by searchBar.kinds.collectAsStateWithLifecycle()
        val tags by searchBar.searchTags.collectAsStateWithLifecycle()
        QuickSearchScreen(
            searchBar = TabsSearchBarState(
                query = query,
                suggestions = suggestions,
                onQueryChange = { query = it; searchBar.onQueryChange(it) },
                expanded = true,
                kinds = kinds,
                onKindToggled = searchBar::onKindToggled,
                tags = tags,
                onTagToggled = searchBar::onTagToggled,
                onExpandedChange = { if (!it) onNavigateBack() },
                // it stays open under the results, to go back to the screen under it from them
                onLeave = {},
            ),
            onNavigateToSearch = onNavigateToSearch,
            onNavigateToTab = onNavigateToTabByTabId,
            onNavigateToPlaylistEntry = onNavigateToPlaylistEntryByEntryId,
        )
    }
}

/** The open search bar, filling the screen */
@Composable
fun QuickSearchScreen(
    searchBar: TabsSearchBarState,
    onNavigateToSearch: (SearchDefinition) -> Unit,
    onNavigateToTab: (tabId: String) -> Unit,
    onNavigateToPlaylistEntry: (entryId: Int) -> Unit,
) {
    Box(modifier = Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background)) {
        TabsSearchBar(
            modifier = Modifier.fillMaxWidth(),
            leadingIcon = { SearchBarBackButton(searchBar, onNavigateBack = {}) },
            state = searchBar,
            onSearch = onNavigateToSearch,
            onNavigateToTab = onNavigateToTab,
            onNavigateToPlaylistEntry = onNavigateToPlaylistEntry,
        )
    }
}

/** Preview of [QuickSearchScreen] before anything is typed */
@Composable
@PhoneAndTabletPreviews
private fun QuickSearchScreenPreview() {
    AppTheme {
        QuickSearchScreen(TabsSearchBarState(query = "", expanded = true), onNavigateToSearch = {}, onNavigateToTab = {}, onNavigateToPlaylistEntry = {})
    }
}
