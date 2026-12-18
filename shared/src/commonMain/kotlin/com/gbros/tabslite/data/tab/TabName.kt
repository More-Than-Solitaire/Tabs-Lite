package com.gbros.tabslite.data.tab

import androidx.room.ColumnInfo

/** A tab's ID and names, read without its content */
data class TabName(
    /** The tab's ID */
    @ColumnInfo(name = "id") val tabId: String,
    /** The song's name */
    @ColumnInfo(name = "song_name") val songName: String,
    /** The song's artist */
    @ColumnInfo(name = "artist_name") val artistName: String,
)
