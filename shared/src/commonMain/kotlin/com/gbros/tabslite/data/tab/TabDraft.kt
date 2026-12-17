package com.gbros.tabslite.data.tab

import androidx.room.ColumnInfo
import androidx.room.Entity
import androidx.room.PrimaryKey

/**
 * An unfinished tab (or fix, or change to the user's own tab) that the user saved to carry on with later. It's
 * kept on this device only, one for each thing the create tab screen can be opened for.
 */
@Entity(tableName = "tab_draft")
data class TabDraft(
    /**
     * What the create tab screen was open for, such as a new tab or a fix to a particular tab
     */
    @PrimaryKey @ColumnInfo(name = "editor") val editor: String,

    /**
     * The draft, as the create tab screen's ViewModel writes and reads it
     */
    @ColumnInfo(name = "draft") val draft: String,
)
