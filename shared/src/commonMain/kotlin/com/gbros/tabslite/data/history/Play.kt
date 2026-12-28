package com.gbros.tabslite.data.history

import androidx.room.ColumnInfo
import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey

/** One time the user opened a tab, and whether they played it; only ever stored on this device */
@Entity(tableName = "play_history", indices = [Index("tab_id")])
data class Play(
    /** The row's ID, or 0 for the database to give it one */
    @PrimaryKey(autoGenerate = true) val id: Int = 0,
    /** The tab that was opened */
    @ColumnInfo(name = "tab_id") val tabId: String,
    /** When it was opened, in ms since the epoch; moved on when it's opened again soon after */
    @ColumnInfo(name = "opened_at") val openedAt: Long,
    /** When it had been open for long enough to count as played, in ms since the epoch; null if it was only opened */
    @ColumnInfo(name = "played_at") val playedAt: Long? = null,
)

/** A tab in the play history, once however often it was opened */
data class RecentTab(
    /** The tab's ID */
    @ColumnInfo(name = "tab_id") val tabId: String,
    /** When it was last opened, or last played, in ms since the epoch */
    val at: Long,
)

/** Which of the tabs in the play history to look for */
enum class Recent {
    /** Every tab that was opened */
    Opened,

    /** Only the tabs that were played */
    Played,
}
