package com.gbros.tabslite.data.servertypes

/**
 * Changes to a tab: a suggested fix, stored at `tabs/{tab_id}/edits/{uid}` (one per user per tab),
 * or an update to the user's own tab ([com.gbros.tabslite.utilities.TabsBackend.updateOwnTab]).
 */
data class TabEditRequestType(
    /** The ID of the tab being changed */
    val tab_id: String = "",
    /** The tab's new content */
    val content: String = "",
    /** The tab's new version description */
    val version_description: String = "",
    /** The tab's new difficulty, a [com.gbros.tabslite.data.tab.TabDifficulty] name */
    val difficulty: String = "",
    /** The tab's new tuning, as text */
    val tuning: String = "",
    /** The tab's new capo fret */
    val capo: Int = 0,
    /** What the user changed, for a suggested fix; empty when updating the user's own tab */
    val summary: String = "",
)
