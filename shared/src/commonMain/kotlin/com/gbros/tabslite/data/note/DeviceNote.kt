package com.gbros.tabslite.data.note

import androidx.room.ColumnInfo
import androidx.room.Entity
import androidx.room.PrimaryKey

/** The user's note on a tab, written without an account; it's only here until [NoteRepository] has added it to one */
@Entity(tableName = "device_note")
data class DeviceNote(
    /** The tab it's on */
    @PrimaryKey @ColumnInfo(name = "tab_id") val tabId: String,
    /** What the user wrote; never blank */
    val text: String,
)
