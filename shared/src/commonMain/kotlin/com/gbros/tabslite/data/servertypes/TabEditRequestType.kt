package com.gbros.tabslite.data.servertypes

/** Stored at `tabs/{tab_id}/edits/{uid}`, one per user per tab. */
data class TabEditRequestType(
    val tab_id: String = "",
    val content: String = "",
    val version_description: String = "",
    val difficulty: String = "",
    val tuning: String = "",
    val capo: Int = 0,
    val summary: String = "",
)
