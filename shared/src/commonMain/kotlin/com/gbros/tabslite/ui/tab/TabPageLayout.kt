package com.gbros.tabslite.ui.tab

import kotlin.math.roundToInt

/** Layout choices for the tab screen that depend on the window or screen size */
object TabPageLayout {
    /** The narrowest screen (by its shortest side) that's treated as a tablet */
    const val LARGE_SCREEN_MIN_WIDTH_DP = 600f

    /** 14 to about 18, readable on a music stand */
    const val LARGE_SCREEN_TEXT_SCALE = 1.3f

    /** The smallest a tab's text gets, in sp */
    const val MIN_TEXT_SIZE_SP = 6f

    /** The biggest a tab's text gets, in sp */
    const val MAX_TEXT_SIZE_SP = 42f

    /** How much smaller each size [largestTextSize] tries first is than the one before */
    private const val FIT_STEP = 1.12f

    /** How many times [largestTextSize] then halves the step, which gets within 1% */
    private const val FIT_HALVINGS = 4

    /**
     * The biggest text size, in sp, at which the song [fits] on the page, or null if it doesn't even at the smallest. Tries the biggest
     * first, as [fits] can stop measuring once it's past the end of the page, which big text soon is.
     */
    fun largestTextSize(fits: (sizeSp: Float) -> Boolean): Float? {
        var tooBig = MAX_TEXT_SIZE_SP
        if (fits(tooBig)) return tooBig
        while (tooBig > MIN_TEXT_SIZE_SP) {
            var size = (tooBig / FIT_STEP).coerceAtLeast(MIN_TEXT_SIZE_SP)
            if (fits(size)) {
                repeat(FIT_HALVINGS) {
                    val between = (size + tooBig) / 2
                    if (fits(between)) size = between else tooBig = between
                }
                return size
            }
            tooBig = size
        }
        return null
    }

    /** The text size a tab starts at, in sp: the system default, made bigger on a tablet */
    fun defaultFontSize(systemDefaultSp: Float, smallestScreenWidthDp: Float): Float =
        if (smallestScreenWidthDp >= LARGE_SCREEN_MIN_WIDTH_DP) systemDefaultSp * LARGE_SCREEN_TEXT_SCALE else systemDefaultSp

    /** Landscape has its own pinned chords setting ([TabChordsUiState.isPinned]) */
    fun isLandscape(widthDp: Float, heightDp: Float): Boolean = widthDp > heightDp

    /** A row of pinned chords across the top of a landscape window would take height from the tab */
    fun chordsInRail(widthDp: Float, heightDp: Float): Boolean = isLandscape(widthDp, heightDp)

    /** The most chord diagrams across the pinned chord rail before the user picks its width: two on a tablet, one on a phone */
    fun maxChordRailColumns(smallestScreenWidthDp: Float): Int =
        if (smallestScreenWidthDp >= LARGE_SCREEN_MIN_WIDTH_DP) 2 else 1

    /** More than one column only when one doesn't fit, so a tablet shows them all without scrolling where it can */
    fun chordRailColumns(maxColumns: Int, oneColumnHeight: Int, availableHeight: Int): Int =
        if (oneColumnHeight > availableHeight) maxColumns.coerceAtLeast(1) else 1

    /** The most chord diagrams across the user can drag the rail to: as many as fit, at most [chordCount], at least one */
    fun widestChordRail(availableWidth: Float, chordWidth: Float, gap: Float, chordCount: Int): Int =
        ((availableWidth + gap) / (chordWidth + gap)).toInt().coerceAtMost(chordCount).coerceAtLeast(1)

    /**
     * [distance] is outwards (negative makes it narrower); [columnWidth] includes the gap between chords. 0 means
     * dragged shut, which unpins the chords (ANDROID-71).
     */
    fun draggedChordRailColumns(startColumns: Int, distance: Float, columnWidth: Float, widest: Int): Int =
        (startColumns + distance / columnWidth).roundToInt().coerceIn(0, widest.coerceAtLeast(1))

    /** The most rows the user can drag the portrait pinned chords to: as many as fit in [availableHeight], at most [chordCount], at least one */
    fun tallestPinnedChords(availableHeight: Float, rowHeight: Float, gap: Float, chordCount: Int): Int =
        widestChordRail(availableWidth = availableHeight, chordWidth = rowHeight, gap = gap, chordCount = chordCount)

    /** How many chords go across each of [rows] rows, so the chords are shared out with no row left empty but the last */
    fun pinnedChordsPerRow(rows: Int, chordCount: Int): Int {
        val r = rows.coerceAtLeast(1)
        return ((chordCount + r - 1) / r).coerceAtLeast(1)
    }

    /** [distance] is downwards (negative makes it shorter); [rowHeight] includes the gap. 0 means dragged shut, which unpins the chords */
    fun draggedPinnedChordRows(startRows: Int, distance: Float, rowHeight: Float, tallest: Int): Int =
        draggedChordRailColumns(startColumns = startRows, distance = distance, columnWidth = rowHeight, widest = tallest)
}
