package com.gbros.tabslite.data.tab

import androidx.room.ColumnInfo
import androidx.room.Entity
import androidx.room.PrimaryKey

/**
 * Stored separately from playlist entries, so the settings apply no matter how the tab was opened.
 * A null value means the user hasn't adjusted that setting for this tab and the default should be used.
 */
@Entity(tableName = "tab_settings")
data class TabSettings(
    @PrimaryKey @ColumnInfo(name = "tab_id") val tabId: String,

    @ColumnInfo(name = "font_size_sp") val fontSizeSp: Float? = null,

    /** 0..1 */
    @ColumnInfo(name = "autoscroll_slider_position") val autoscrollSliderPosition: Float? = null,
)
