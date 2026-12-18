package com.gbros.tabslite.data.tab

import androidx.room.ColumnInfo
import androidx.room.Entity
import androidx.room.PrimaryKey

/** Kept on this device only, one for each thing the create tab screen can be opened for. */
@Entity(tableName = "tab_draft")
data class TabDraft(
    @PrimaryKey @ColumnInfo(name = "editor") val editor: String,

    @ColumnInfo(name = "draft") val draft: String,
)
