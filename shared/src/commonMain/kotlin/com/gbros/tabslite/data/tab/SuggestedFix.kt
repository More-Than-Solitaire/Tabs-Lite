package com.gbros.tabslite.data.tab

import androidx.room.ColumnInfo
import androidx.room.Entity
import com.gbros.tabslite.data.servertypes.TabEditRequestType

/** A fix an account suggested to a tab that's waiting for review, kept so the tab shows it to them, offline too */
@Entity(tableName = "suggested_fix", primaryKeys = ["tab_id", "uid"])
data class SuggestedFix(
    /** The tab the fix is to */
    @ColumnInfo(name = "tab_id") val tabId: String,
    /** The account that suggested it, the only one it's shown to */
    @ColumnInfo(name = "uid") val uid: String,
    /** The tab's content with the fix */
    @ColumnInfo(name = "content") val content: String,
    /** The version description with the fix */
    @ColumnInfo(name = "version_description") val versionDescription: String,
    /** The difficulty with the fix, a [TabDifficulty] name */
    @ColumnInfo(name = "difficulty") val difficulty: String,
    /** The tuning with the fix, as text */
    @ColumnInfo(name = "tuning") val tuning: String,
    /** The capo fret with the fix */
    @ColumnInfo(name = "capo") val capo: Int,
) {
    /** [edit] as suggested by the account [uid] */
    constructor(edit: TabEditRequestType, uid: String) : this(edit.tab_id, uid, edit.content, edit.version_description, edit.difficulty, edit.tuning, edit.capo)

    /** [tab] as it will be once the fix is approved. Only for showing: storing it would replace the tab everyone else has. */
    fun applyTo(tab: Tab): Tab = tab.copy(
        content = content,
        versionDescription = versionDescription,
        difficulty = difficulty.ifBlank { tab.difficulty },
        tuning = tuning.ifBlank { tab.tuning },
        capo = capo,
    )
}
