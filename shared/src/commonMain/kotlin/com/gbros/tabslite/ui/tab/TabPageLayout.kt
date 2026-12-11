package com.gbros.tabslite.ui.tab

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
     * Whether pinned chords go in a rail down the side rather than a row across the top: in a
     * landscape window ([widthDp] wider than [heightDp]), where a row would take height from the tab
     */
    fun chordsInRail(widthDp: Float, heightDp: Float): Boolean = widthDp > heightDp

    /**
     * The most chord diagrams across the pinned chord rail can be: two on a tablet, one on a phone
     */
    fun maxChordRailColumns(smallestScreenWidthDp: Float): Int =
        if (smallestScreenWidthDp >= LARGE_SCREEN_MIN_WIDTH_DP) 2 else 1

    /**
     * How many chord diagrams across the pinned chord rail is: one if they fit in one column of
     * [oneColumnHeight] in the [availableHeight], or else up to [maxColumns], so a tablet shows them
     * all without scrolling where it can
     */
    fun chordRailColumns(maxColumns: Int, oneColumnHeight: Int, availableHeight: Int): Int =
        if (oneColumnHeight > availableHeight) maxColumns.coerceAtLeast(1) else 1
}
