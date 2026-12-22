package com.gbros.tabslite.data.tab

import androidx.room.ColumnInfo
import androidx.room.Entity
import androidx.room.PrimaryKey

/** Kept on this device only, usually one for each thing the create tab screen can be opened for. */
@Entity(tableName = "tab_draft")
data class TabDraft(
    /**
     * What the create tab screen was open for (e.g. `new`, or `fix:` and the tab ID); a draft saved while there was
     * another for the same thing has a number after it (`new#2`)
     */
    @PrimaryKey @ColumnInfo(name = "editor") val editor: String,

    /** The draft as the create tab screen's ViewModel encodes it */
    @ColumnInfo(name = "draft") val draft: String,
) {
    companion object {
        /** Between what the screen was open for and the draft's number; IDs never have it */
        const val NUMBER_SEPARATOR = "#"

        /** The number of the draft saved under [editor]: 1 without one, and higher for later drafts */
        fun numberOf(editor: String): Int = editor.substringAfterLast(NUMBER_SEPARATOR, "").toIntOrNull() ?: 1
    }
}
