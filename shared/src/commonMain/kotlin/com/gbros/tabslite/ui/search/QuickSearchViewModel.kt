package com.gbros.tabslite.ui.search

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.gbros.tabslite.data.TabRepository

/** The search bar opened over another screen, by a keyboard shortcut */
class QuickSearchViewModel(
    /** Where the suggestions come from */
    tabs: TabRepository,
) : ViewModel() {
    /** The search bar, empty to start with */
    val tabSearchBarViewModel = TabSearchBarViewModel(tabs = tabs, scope = viewModelScope)
}
