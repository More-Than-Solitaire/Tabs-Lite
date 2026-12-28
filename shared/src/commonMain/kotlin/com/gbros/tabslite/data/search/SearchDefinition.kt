package com.gbros.tabslite.data.search

import com.gbros.tabslite.data.history.Recent
import com.gbros.tabslite.data.tab.TabType

/** Everything a search looks for */
data class SearchDefinition(
    /** What was typed, with the syntax of [com.gbros.tabslite.data.filter.SearchText]; may be empty */
    val query: String = "",
    /** The kinds of tab to find, or null for the usual ones: every kind on this device, and the ones the user's settings say on tabslite.com */
    val kinds: Set<TabType>? = null,
    /** The IDs of tags every result must have */
    val tagIds: Set<Int> = emptySet(),
    /** Only find tabs that were opened or played on this device */
    val recent: Recent? = null,
) {
    /** Whether only this device's songs are searched, so nothing is sent and it works offline */
    val isLocal: Boolean get() = tagIds.isNotEmpty() || recent != null

    /** Whether there's nothing to look for */
    val isEmpty: Boolean get() = query.isBlank() && !isLocal
}
