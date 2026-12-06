package com.gbros.tabslite.data.tab

import androidx.room.ColumnInfo

/**
 * The names shown for a tab in a list, without loading its content
 */
data class TabName(
    @ColumnInfo(name = "id") val tabId: String,
    @ColumnInfo(name = "song_name") val songName: String,
    @ColumnInfo(name = "artist_name") val artistName: String,
)
