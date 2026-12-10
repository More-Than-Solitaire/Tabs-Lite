package com.gbros.tabslite.data.servertypes

/**
 * A signed in user's suggested fix to the tab with [tab_id] (typos, chord placement, moving notes
 * into the description). It's stored at `tabs/{tab_id}/edits/{uid}`, one per user per tab, and
 * replaces the tab's content once a moderator approves it.
 */
data class TabEditRequestType(
    val tab_id: String = "",
    val content: String = "",
    val version_description: String = "",
    val difficulty: String = "",
    val tuning: String = "",
    val capo: Int = 0,

    /**
     * What the user changed, for the moderator
     */
    val summary: String = "",
)
