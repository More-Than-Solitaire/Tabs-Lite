package com.gbros.tabslite.data.search

import kotlinx.serialization.Serializable

/** A saved search in a backup file, which `BACKUP_FORMAT.md` describes; importing leaves out one the user already has */
@Serializable
data class SavedSearchBackup(
    /** [SavedSearch.name], or null for a "Recently played" that was changed but not renamed */
    val name: String? = null,
    /** [SavedSearch.query] */
    val query: String = "",
    /** [SavedSearch.kinds] */
    val kinds: List<String> = emptyList(),
    /** The names of the tags, as their IDs aren't in the file */
    val tags: List<String> = emptyList(),
    /** `opened` or `played` for songs in the device's play history, or null for any song */
    val recent: String? = null,
)
