package com.gbros.tabslite.data.tab

import androidx.room.ColumnInfo
import androidx.room.Entity
import androidx.room.PrimaryKey

/** Kept on this device only, one for each thing the create tab screen can be opened for. */
@Entity(tableName = "tab_draft")
data class TabDraft(
    /** What the create tab screen was open for (e.g. `new`, or `fix:` and the tab ID) */
    @PrimaryKey @ColumnInfo(name = "editor") val editor: String,

    /** The draft as the create tab screen's ViewModel encodes it */
    @ColumnInfo(name = "draft") val draft: String,
)
