package com.gbros.tabslite.data.search

import androidx.room.ColumnInfo
import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey
import com.gbros.tabslite.data.history.Recent
import com.gbros.tabslite.data.tab.TabType
import com.gbros.tabslite.data.tag.SongTag
import kotlin.uuid.Uuid

/** A search the user kept, which is listed with the playlists but finds its songs again each time it's opened */
@Entity(tableName = "saved_search", indices = [Index(value = ["sync_id"], unique = true)])
data class SavedSearch(
    /** Local row ID */
    @PrimaryKey(autoGenerate = true) @ColumnInfo(name = "id") val id: Int = 0,

    /** The account's `savedSearches/{uid}/items/{syncId}` document. Unlike [id], it's the same on every device. */
    @ColumnInfo(name = "sync_id") val syncId: String = Uuid.random().toHexString(),

    /** Its name as [cleanName] leaves it, or null for "Recently played" until it's renamed, which screens show translated */
    @ColumnInfo(name = "name") val name: String?,

    /** [SearchDefinition.query] */
    @ColumnInfo(name = "search_query") val query: String = "",

    /** The names of [SearchDefinition.kinds]; empty for null */
    @ColumnInfo(name = "kinds") val kinds: List<String> = emptyList(),

    /** The [SongTag.syncId] of each of [SearchDefinition.tagIds], some of which may have been deleted */
    @ColumnInfo(name = "tags") val tags: List<String> = emptyList(),

    /** [SearchDefinition.recent] */
    @ColumnInfo(name = "recent") val recent: Recent? = null,

    /** In milliseconds ([kotlin.time.Clock.System]) */
    @ColumnInfo(name = "date_created") val dateCreated: Long,

    /** When the user last renamed or changed it, in milliseconds */
    @ColumnInfo(name = "date_modified") val dateModified: Long = dateCreated,
) {
    companion object {
        /** The longest name, in characters, which the account's copy allows */
        const val MAX_NAME_LENGTH = 100

        /** The most saved searches one user can have */
        const val MAX_SAVED_SEARCHES = 200

        /** The longest query, in characters, which the account's copy allows */
        const val MAX_QUERY_LENGTH = 500

        /** The [syncId] of the "Recently played" search everyone starts with, so it's the same one on every device */
        const val RECENTLY_PLAYED_SYNC_ID = "00000000000000000000000000000001"

        /** The search everyone starts with */
        fun recentlyPlayed(now: Long) = SavedSearch(syncId = RECENTLY_PLAYED_SYNC_ID, name = null, recent = Recent.Played, dateCreated = now)

        /** [name] as it's stored: on one line, without spaces around it and at most [MAX_NAME_LENGTH] long; empty if there's nothing left */
        fun cleanName(name: String): String {
            val line = name.trim().replace(Regex("\\s+"), " ")
            if (line.length <= MAX_NAME_LENGTH) return line
            // half of an emoji isn't text
            val end = if (line[MAX_NAME_LENGTH - 1].isHighSurrogate()) MAX_NAME_LENGTH - 1 else MAX_NAME_LENGTH
            return line.take(end).trim()
        }
    }
}

/** A [SavedSearch] with its tags looked up among the user's */
data class SavedSearchDetails(
    /** The stored search */
    val search: SavedSearch,
    /** What it looks for, without the tags that were deleted */
    val definition: SearchDefinition,
    /** The names of the tags in [definition], by name */
    val tagNames: List<String> = emptyList(),
    /** Whether a tag it looked for was deleted */
    val hasMissingTag: Boolean = false,
) {
    /** Its local ID */
    val id: Int get() = search.id

    companion object {
        /** [search] with its tags found in [tags] */
        fun of(search: SavedSearch, tags: List<SongTag>): SavedSearchDetails {
            val found = tags.filter { it.syncId in search.tags }
            val kinds = search.kinds.mapNotNullTo(LinkedHashSet()) { name -> TabType.entries.firstOrNull { it.name == name } }
            return SavedSearchDetails(
                search = search,
                definition = SearchDefinition(search.query, kinds.ifEmpty { null }, found.mapTo(LinkedHashSet()) { it.tagId }, search.recent),
                tagNames = found.map { it.name }.sortedBy { SongTag.key(it) },
                hasMissingTag = found.size < search.tags.toSet().size,
            )
        }
    }
}
