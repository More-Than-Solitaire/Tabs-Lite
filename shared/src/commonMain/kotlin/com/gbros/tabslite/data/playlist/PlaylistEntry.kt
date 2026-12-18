package com.gbros.tabslite.data.playlist

import com.gbros.tabslite.utilities.AppLog
import androidx.room.ColumnInfo
import androidx.room.Embedded
import androidx.room.Entity
import androidx.room.PrimaryKey
import androidx.room.Relation
import com.gbros.tabslite.data.sync.PlaylistSync
import com.gbros.tabslite.data.tab.Tab
import com.gbros.tabslite.utilities.ErrorReports
import com.gbros.tabslite.utilities.TAG

/**
 * Playlists are doubly linked lists of entries, so inserting, removing or reordering entries must keep
 * both links right. When adding a field, add it to [COLUMNS] and [toBindArgs] too.
 */
@Entity(tableName = "playlist_entry")
data class PlaylistEntry(
    @PrimaryKey(autoGenerate = true) @ColumnInfo(name = "entry_id") val entryId: Int = 0,

    @ColumnInfo(name = "playlist_id") val playlistId: Int,
    @ColumnInfo(name = "tab_id") val tabId: String,

    /** Null for the last entry */
    @ColumnInfo(name = "next_entry_id") val nextEntryId: Int?,

    /** Null for the first entry */
    @ColumnInfo(name = "prev_entry_id") val prevEntryId: Int?,

    /** In milliseconds ([kotlin.time.Clock.System]) */
    @ColumnInfo(name = "date_added") val dateAdded: Long,

    /** Each entry saves its own transposition, so transposing a tab in one playlist doesn't transpose it everywhere */
    @ColumnInfo(name = "transpose") val transpose: Int,
) {
    /** In [COLUMNS] order, for writing entries with raw SQL ([com.gbros.tabslite.data.AppDatabase.replaceTopTabs]) */
    fun toBindArgs(): List<Any?> = listOf(entryId, playlistId, tabId, nextEntryId, prevEntryId, dateAdded, transpose)

    fun toSyncEntry() = PlaylistSync.Entry(tabId, transpose, dateAdded)

    companion object {
        /** In [toBindArgs] order */
        val COLUMNS = listOf("entry_id", "playlist_id", "tab_id", "next_entry_id", "prev_entry_id", "date_added", "transpose")

        /**
         * Both links of each entry must match the order: moving and removing entries relies on the previous links too.
         * @throws BrokenLinkedListException if the links don't form one list, with a best-effort order
         */
        fun <T> sortLinkedList(items: List<T>, entryOf: (T) -> PlaylistEntry): List<T> {
            val itemsById = items.associateBy { entryOf(it).entryId }
            val sorted = mutableListOf<T>()
            val usedIds = mutableSetOf<Int>()

            var current = items.firstOrNull { entryOf(it).prevEntryId == null }
            while (current != null) {
                val entry = entryOf(current)
                sorted.add(current)
                usedIds.add(entry.entryId)

                val nextId = entry.nextEntryId
                if (nextId != null && nextId in usedIds) {
                    val errorMessage = "Error!  Playlist ${entry.playlistId} linked list is broken: circular reference"
                    ErrorReports.problem(TAG, errorMessage, "playlist.linked_list.circular")
                    val remaining = items.map { entryOf(it).entryId }.filter { it !in usedIds }
                    throw BrokenLinkedListException(errorMessage, sorted.map { entryOf(it).entryId } + remaining)
                }
                current = itemsById[nextId]
            }

            if (sorted.size < items.size) {
                val remaining = items.filter { entryOf(it).entryId !in usedIds }
                val errorString = buildString {
                    append("Error! Playlist ${entryOf(items[0]).playlistId} linked list is broken. Elements remaining after list traversal:\n")
                    for (item in remaining) {
                        val e = entryOf(item)
                        append("{playlistId: ${e.playlistId}, entryId: ${e.entryId}, nextEntryId: ${e.nextEntryId}, prevEntryId: ${e.prevEntryId}},\n")
                    }
                }
                ErrorReports.problem(TAG, errorString, "playlist.linked_list.broken")
                sorted.addAll(remaining)
                throw BrokenLinkedListException(errorString, sorted.map { entryOf(it).entryId })
            }

            val mislinked = sorted.indices.firstOrNull { index ->
                val entry = entryOf(sorted[index])
                entry.prevEntryId != sorted.getOrNull(index - 1)?.let { entryOf(it).entryId } ||
                    entry.nextEntryId != sorted.getOrNull(index + 1)?.let { entryOf(it).entryId }
            }
            if (mislinked != null) {
                val e = entryOf(sorted[mislinked])
                val errorMessage = "Error! Playlist ${e.playlistId} linked list is broken: entry ${e.entryId} (next ${e.nextEntryId}, previous ${e.prevEntryId}) doesn't link back to its neighbours"
                ErrorReports.problem(TAG, errorMessage, "playlist.linked_list.mislinked")
                throw BrokenLinkedListException(errorMessage, sorted.map { entryOf(it).entryId })
            }

            return sorted
        }

        fun sortLinkedList(entries: List<PlaylistEntry>): List<PlaylistEntry> = sortLinkedList(entries) { it }
    }
}

data class PlaylistTab(
    @Embedded val tab: Tab,
    @Embedded val entry: PlaylistEntry,
)

/** [tab] is null if the tab isn't stored yet */
data class PlaylistEntryWithTab(
    @Embedded val entry: PlaylistEntry,
    @Relation(parentColumn = "tab_id", entityColumn = "id") val tab: Tab?,
)

class BrokenLinkedListException(
    message: String,
    /** The best order that could be found */
    val orderedEntryIds: List<Int>,
) : Exception(message)

/** [entryId] and [playlistId] are null if the tab isn't in a playlist */
data class TabSuggestion(
    @Embedded val tab: Tab,
    @ColumnInfo(name = "entry_id") val entryId: Int?,
    @ColumnInfo(name = "playlist_id") val playlistId: Int?,
)
