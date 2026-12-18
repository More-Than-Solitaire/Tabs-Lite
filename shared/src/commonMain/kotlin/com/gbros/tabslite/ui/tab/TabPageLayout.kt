package com.gbros.tabslite.ui.tab

import kotlin.math.roundToInt

object TabPageLayout {
    /** The narrowest screen (by its shortest side) that's treated as a tablet */
    const val LARGE_SCREEN_MIN_WIDTH_DP = 600f

    /** 14 to about 18, readable on a music stand */
    const val LARGE_SCREEN_TEXT_SCALE = 1.3f

    fun defaultFontSize(systemDefaultSp: Float, smallestScreenWidthDp: Float): Float =
        if (smallestScreenWidthDp >= LARGE_SCREEN_MIN_WIDTH_DP) systemDefaultSp * LARGE_SCREEN_TEXT_SCALE else systemDefaultSp

    /** Landscape has its own pinned chords setting ([TabChordsUiState.isPinned]) */
    fun isLandscape(widthDp: Float, heightDp: Float): Boolean = widthDp > heightDp

    /** A row of pinned chords across the top of a landscape window would take height from the tab */
    fun chordsInRail(widthDp: Float, heightDp: Float): Boolean = isLandscape(widthDp, heightDp)

    fun maxChordRailColumns(smallestScreenWidthDp: Float): Int =
        if (smallestScreenWidthDp >= LARGE_SCREEN_MIN_WIDTH_DP) 2 else 1

    /** More than one column only when one doesn't fit, so a tablet shows them all without scrolling where it can */
    fun chordRailColumns(maxColumns: Int, oneColumnHeight: Int, availableHeight: Int): Int =
        if (oneColumnHeight > availableHeight) maxColumns.coerceAtLeast(1) else 1

    fun widestChordRail(availableWidth: Float, chordWidth: Float, gap: Float, chordCount: Int): Int =
        ((availableWidth + gap) / (chordWidth + gap)).toInt().coerceAtMost(chordCount).coerceAtLeast(1)

    /** [distance] is outwards (negative makes it narrower); [columnWidth] includes the gap between chords. */
    fun draggedChordRailColumns(startColumns: Int, distance: Float, columnWidth: Float, widest: Int): Int =
        (startColumns + distance / columnWidth).roundToInt().coerceIn(1, widest.coerceAtLeast(1))
}
