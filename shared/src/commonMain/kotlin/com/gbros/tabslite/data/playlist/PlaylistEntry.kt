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
 * A tab in a playlist (a tab can be in a playlist more than once). Playlists are doubly linked
 * lists of entries, so inserting, removing or reordering entries must keep both links right.
 *
 * When adding a field, add it to [COLUMNS] and [toBindArgs] too.
 */
@Entity(tableName = "playlist_entry")
data class PlaylistEntry(
    @PrimaryKey(autoGenerate = true) @ColumnInfo(name = "entry_id") val entryId: Int = 0,

    /**
     * The playlist this entry is in
     */
    @ColumnInfo(name = "playlist_id") val playlistId: Int,
    @ColumnInfo(name = "tab_id") val tabId: String,

    /**
     * The next entry in this playlist, or null if this is the last one
     */
    @ColumnInfo(name = "next_entry_id") val nextEntryId: Int?,

    /**
     * The previous entry in this playlist, or null if this is the first one
     */
    @ColumnInfo(name = "prev_entry_id") val prevEntryId: Int?,

    /**
     * When this entry was added to the playlist, in milliseconds ([kotlin.time.Clock.System])
     */
    @ColumnInfo(name = "date_added") val dateAdded: Long,

    /**
     * Each entry saves its own transposition, so transposing a tab in one playlist doesn't
     * transpose it everywhere
     */
    @ColumnInfo(name = "transpose") val transpose: Int,
) {
    /**
     * This entry's values in [COLUMNS] order, for writing entries with raw SQL
     * ([com.gbros.tabslite.data.AppDatabase.replaceTopTabs])
     */
    fun toBindArgs(): List<Any?> = listOf(entryId, playlistId, tabId, nextEntryId, prevEntryId, dateAdded, transpose)

    /**
     * What a synced playlist keeps of this entry
     */
    fun toSyncEntry() = PlaylistSync.Entry(tabId, transpose, dateAdded)

    companion object {
        /**
         * Every column of the playlist_entry table, in [toBindArgs] order
         */
        val COLUMNS = listOf("entry_id", "playlist_id", "tab_id", "next_entry_id", "prev_entry_id", "date_added", "transpose")

        /**
         * Order [items] by following their entries' links from the first entry. Both links of each
         * entry must match that order: moving and removing entries relies on the previous links too.
         *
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
                    // keep the order up to where it went back, then the entries it never reached
                    val remaining = items.map { entryOf(it).entryId }.filter { it !in usedIds }
                    throw BrokenLinkedListException(errorMessage, sorted.map { entryOf(it).entryId } + remaining)
                }
                current = itemsById[nextId]
            }

            if (sorted.size < items.size) {
                // add any remaining elements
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

/**
 * A playlist entry with its tab
 */
data class PlaylistTab(
    @Embedded val tab: Tab,
    @Embedded val entry: PlaylistEntry,
)

/**
 * A playlist entry with its tab, or null if the tab isn't stored yet
 */
data class PlaylistEntryWithTab(
    @Embedded val entry: PlaylistEntry,
    @Relation(parentColumn = "tab_id", entityColumn = "id") val tab: Tab?,
)

/**
 * Thrown when a playlist's links don't form one list: a circular reference, no first entry, or
 * entries that can't be reached from the first one
 */
class BrokenLinkedListException(
    message: String,

    /**
     * The entry IDs in the best order that could be found
     */
    val orderedEntryIds: List<Int>,
) : Exception(message)

/**
 * A tab suggested while typing a search, with the playlist entry it's in, if it's in one
 */
data class TabSuggestion(
    @Embedded val tab: Tab,
    @ColumnInfo(name = "entry_id") val entryId: Int?,
    @ColumnInfo(name = "playlist_id") val playlistId: Int?,
)
