package com.gbros.tabslite.data.history

import androidx.room.ColumnInfo
import com.gbros.tabslite.data.tab.Tab

/** The last time one tab was played */
data class LastPlay(
    /** The tab's ID */
    @ColumnInfo(name = "tab_id") val tabId: String,
    /** The ID of its song, or null if the tab isn't stored */
    @ColumnInfo(name = "song_id") val songId: String?,
    /** When it was, in ms since the epoch */
    val at: Long,
)

/** When songs were last played on this device, whichever version of them that was */
data class LastPlays(
    /** The last play of each tab */
    private val plays: Set<LastPlay> = emptySet(),
) {
    /** When each tab was last played, by its ID */
    private val byTab: Map<String, Long> = plays.associate { it.tabId to it.at }

    /** When any version of each song was last played, by the song's ID */
    private val bySong: Map<String, Long> = plays.filter { isKnownSong(it.songId) }.groupBy { it.songId.orEmpty() }.mapValues { (_, versions) -> versions.maxOf { it.at } }

    /** When [tab]'s song was last played, in ms since the epoch, or null if there's no record of it */
    fun of(tab: Tab): Long? = (if (isKnownSong(tab.songId)) bySong[tab.songId] else null) ?: byTab[tab.tabId]

    /** Whether a tab in this isn't in [later] any more, because it was removed from the history */
    fun isForgottenIn(later: LastPlays): Boolean = !later.byTab.keys.containsAll(byTab.keys)

    private companion object {
        /** Whether [songId] says which song a tab is of; "0" is a tab whose song isn't known */
        fun isKnownSong(songId: String?): Boolean = !songId.isNullOrBlank() && songId != "0"
    }
}
