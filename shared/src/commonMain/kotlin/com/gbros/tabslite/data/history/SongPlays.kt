package com.gbros.tabslite.data.history

import androidx.room.ColumnInfo
import com.gbros.tabslite.data.tab.Tab

/** When and how often one tab was played */
data class TabPlays(
    /** The tab's ID */
    @ColumnInfo(name = "tab_id") val tabId: String,
    /** The ID of its song, or null if the tab isn't stored */
    @ColumnInfo(name = "song_id") val songId: String?,
    /** When it was last played, in ms since the epoch */
    @ColumnInfo(name = "last_at") val lastAt: Long,
    /** How many times it was played, for as long as the history goes back */
    val count: Int = 1,
)

/** When and how often songs were played on this device, whichever version of them that was */
data class SongPlays(
    /** The plays of each tab */
    private val plays: Set<TabPlays> = emptySet(),
) {
    /** The plays of each tab, by its ID */
    private val byTab: Map<String, TabPlays> = plays.associateBy { it.tabId }

    /** The plays of all versions of each song, by the song's ID */
    private val bySong: Map<String, List<TabPlays>> = plays.filter { isKnownSong(it.songId) }.groupBy { it.songId.orEmpty() }

    /** When [tab]'s song was last played, in ms since the epoch, or null if there's no record of it */
    fun lastPlayed(tab: Tab): Long? = of(tab).maxOfOrNull { it.lastAt }

    /** How many times [tab]'s song was played, as far as there's a record of it */
    fun count(tab: Tab): Int = of(tab).sumOf { it.count }

    /** Whether a tab in this isn't in [later] any more, because it was removed from the history */
    fun isForgottenIn(later: SongPlays): Boolean = !later.byTab.keys.containsAll(byTab.keys)

    /** The plays of every version of [tab]'s song, or only its own if its song isn't known */
    private fun of(tab: Tab): List<TabPlays> = (if (isKnownSong(tab.songId)) bySong[tab.songId] else null) ?: listOfNotNull(byTab[tab.tabId])

    private companion object {
        /** Whether [songId] says which song a tab is of; "0" is a tab whose song isn't known */
        fun isKnownSong(songId: String?): Boolean = !songId.isNullOrBlank() && songId != "0"
    }
}
