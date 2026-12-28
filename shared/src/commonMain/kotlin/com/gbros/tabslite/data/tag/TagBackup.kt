package com.gbros.tabslite.data.tag

import kotlinx.serialization.Serializable

/** A tag in a backup file, which `BACKUP_FORMAT.md` describes; importing merges it into a tag of the same name */
@Serializable
data class TagBackup(
    /** [SongTag.name] */
    val name: String,
    /** [SongTag.color], or null if the file has none */
    val color: String? = null,
    /** The IDs of the songs' tabs, first tagged first */
    val tabIds: List<String> = emptyList(),
)
