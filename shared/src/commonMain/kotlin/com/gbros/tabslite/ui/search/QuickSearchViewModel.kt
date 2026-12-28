package com.gbros.tabslite.ui.search

import com.gbros.tabslite.data.search.LocalSearch
import com.gbros.tabslite.data.tag.TagRepository
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.gbros.tabslite.data.SettingsRepository
import com.gbros.tabslite.data.TabRepository

/** The search bar opened over another screen, by a keyboard shortcut */
class QuickSearchViewModel(
    /** Where the suggestions come from */
    tabs: TabRepository,
    /** The user's tags, to search by */
    tags: TagRepository,
    /** Finds songs by tag and play history */
    localSearch: LocalSearch,
    /** Where the kinds of tab searches look for are saved */
    settings: SettingsRepository,
) : ViewModel() {
    /** The search bar, empty to start with */
    val tabSearchBarViewModel = TabSearchBarViewModel(tabs = tabs, tags = tags, localSearch = localSearch, settings = settings, scope = viewModelScope)
}
