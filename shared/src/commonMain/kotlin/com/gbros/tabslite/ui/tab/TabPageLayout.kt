package com.gbros.tabslite.ui.tab

import kotlin.math.roundToInt

/**
 * How a tab is laid out on large screens, such as a tablet on a music stand
 */
object TabPageLayout {
    /**
     * The narrowest screen (by its shortest side) that's treated as a tablet, which gets bigger
     * default text and two chord diagrams across in the pinned chord rail
     */
    const val LARGE_SCREEN_MIN_WIDTH_DP = 600f

    /**
     * How much bigger the default text is on a tablet than the system's default text size: 14 to
     * about 18, readable on a music stand
     */
    const val LARGE_SCREEN_TEXT_SCALE = 1.3f

    /**
     * The text size a tab starts at (unless the user zoomed it), from the system's default text
     * size and the length of the screen's shortest side
     */
    fun defaultFontSize(systemDefaultSp: Float, smallestScreenWidthDp: Float): Float =
        if (smallestScreenWidthDp >= LARGE_SCREEN_MIN_WIDTH_DP) systemDefaultSp * LARGE_SCREEN_TEXT_SCALE else systemDefaultSp

    /**
     * Whether a window [widthDp] wide and [heightDp] high is landscape, which has its own pinned
     * chords setting ([TabChordsUiState.isPinned])
     */
    fun isLandscape(widthDp: Float, heightDp: Float): Boolean = widthDp > heightDp

    /**
     * Whether pinned chords go in a rail down the side rather than a row across the top: in a
     * landscape window, where a row would take height from the tab
     */
    fun chordsInRail(widthDp: Float, heightDp: Float): Boolean = isLandscape(widthDp, heightDp)

    /**
     * The most chord diagrams across the pinned chord rail can be until the user chooses its width:
     * two on a tablet, one on a phone
     */
    fun maxChordRailColumns(smallestScreenWidthDp: Float): Int =
        if (smallestScreenWidthDp >= LARGE_SCREEN_MIN_WIDTH_DP) 2 else 1

    /**
     * How many chord diagrams across the pinned chord rail is until the user chooses its width: one
     * if they fit in one column of [oneColumnHeight] in the [availableHeight], or else up to
     * [maxColumns], so a tablet shows them all without scrolling where it can
     */
    fun chordRailColumns(maxColumns: Int, oneColumnHeight: Int, availableHeight: Int): Int =
        if (oneColumnHeight > availableHeight) maxColumns.coerceAtLeast(1) else 1

    /**
     * The most chord diagrams across the user can make the pinned chord rail: as many as fit in
     * [availableWidth] (at [chordWidth] each, [gap] apart), but no more than the tab's [chordCount],
     * and at least one
     */
    fun widestChordRail(availableWidth: Float, chordWidth: Float, gap: Float, chordCount: Int): Int =
        ((availableWidth + gap) / (chordWidth + gap)).toInt().coerceAtMost(chordCount).coerceAtLeast(1)

    /**
     * How many chord diagrams across the rail becomes when its edge is dragged [distance] outwards
     * (negative makes it narrower) from [startColumns]: the nearest whole number of chords, each
     * [columnWidth] including the space between them, up to [widest]
     */
    fun draggedChordRailColumns(startColumns: Int, distance: Float, columnWidth: Float, widest: Int): Int =
        (startColumns + distance / columnWidth).roundToInt().coerceIn(1, widest.coerceAtLeast(1))
}
