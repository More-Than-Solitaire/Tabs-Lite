package com.gbros.tabslite.data.tag

import androidx.room.ColumnInfo
import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey
import com.gbros.tabslite.data.filter.SearchText
import kotlin.uuid.Uuid

/** One of the user's own labels for songs, like "Campfire" (not a guitar tab); free for everyone, and any song can have it */
@Entity(tableName = "tag", indices = [Index(value = ["sync_id"], unique = true)])
data class SongTag(
    /** Local row ID */
    @PrimaryKey(autoGenerate = true) @ColumnInfo(name = "id") val tagId: Int = 0,

    /** Its name as [cleanName] leaves it; no two tags have the same [key] */
    @ColumnInfo(name = "name") val name: String,

    /** Any #RRGGBB in capitals, not only a [TagColor]; [TagChipColors] has what to draw with it */
    @ColumnInfo(name = "color", defaultValue = TagColor.DEFAULT_HEX) val color: String = TagColor.DEFAULT_HEX,

    /** The account's `tags/{uid}/items/{syncId}` document. Unlike [tagId], it's the same on every device. */
    @ColumnInfo(name = "sync_id") val syncId: String = Uuid.random().toHexString(),

    /** In milliseconds ([kotlin.time.Clock.System]) */
    @ColumnInfo(name = "date_created") val dateCreated: Long,
) {
    companion object {
        /** The longest name, in characters */
        const val MAX_NAME_LENGTH = 30

        /** The most tags one user can have */
        const val MAX_TAGS = 200

        /** The most songs one tag can have, which the account's copy allows */
        const val MAX_SONGS = 5_000

        /** [name] as it's stored: on one line, without spaces around it and at most [MAX_NAME_LENGTH] long; empty if there's nothing left */
        fun cleanName(name: String): String {
            val line = name.trim().replace(Regex("\\s+"), " ")
            if (line.length <= MAX_NAME_LENGTH) return line
            // half of an emoji isn't text
            val end = if (line[MAX_NAME_LENGTH - 1].isHighSurrogate()) MAX_NAME_LENGTH - 1 else MAX_NAME_LENGTH
            return line.take(end).trim()
        }

        /** What makes two names the same tag: case, accents and apostrophes don't matter */
        fun key(name: String): String = SearchText.fold(cleanName(name)).ifEmpty { cleanName(name) }
    }
}

/** That a song has a tag. The tab stays tagged when it isn't in Favorites or a playlist, and may not be stored yet. */
@Entity(tableName = "tab_tag", primaryKeys = ["tag_id", "tab_id"], indices = [Index("tab_id")])
data class TaggedTab(
    /** The [SongTag.tagId] */
    @ColumnInfo(name = "tag_id") val tagId: Int,
    /** The ID of the tab */
    @ColumnInfo(name = "tab_id") val tabId: String,
    /** When the song was tagged, in milliseconds */
    @ColumnInfo(name = "date_added") val dateAdded: Long,
)

/** The tags in the order they're listed */
fun List<SongTag>.byName(): List<SongTag> = sortedWith(compareBy({ SongTag.key(it.name) }, { it.name }))
