package com.gbros.tabslite.ui.tab

import com.gbros.tabslite.data.tab.TabContentBlock

/**
 * How a tab's content is laid out on large screens: its default text size, and the pages of
 * columns it's split into when it's shown in more than one column.
 *
 * In columns, a tab reads like a printed songbook: the first column top to bottom, then the next,
 * and each page is as tall as the screen, so scrolling (or a page turner) by a page shows the next
 * set of columns. Blocks are never split between columns.
 */
object TabPageLayout {
    /**
     * The narrowest screen (by its shortest side) that's treated as a tablet, which gets bigger
     * default text
     */
    const val LARGE_SCREEN_MIN_WIDTH_DP = 600f

    /**
     * How much bigger the default text is on a tablet than the system's default text size: 14 to
     * about 18, readable on a music stand
     */
    const val LARGE_SCREEN_TEXT_SCALE = 1.3f

    /**
     * The longest a block can be and still be a heading (like "[Chorus]" or "Verse 2:"), which is
     * kept in the same column as the block after it
     */
    private const val MAX_HEADING_LENGTH = 40

    /**
     * The text size a tab starts at (unless the user zoomed it), from the system's default text
     * size and the length of the screen's shortest side
     */
    fun defaultFontSize(systemDefaultSp: Float, smallestScreenWidthDp: Float): Float =
        if (smallestScreenWidthDp >= LARGE_SCREEN_MIN_WIDTH_DP) systemDefaultSp * LARGE_SCREEN_TEXT_SCALE else systemDefaultSp

    /**
     * Whether [block] is a heading, kept with the block after it rather than left alone at the
     * bottom of a column
     */
    fun isHeading(block: TabContentBlock): Boolean {
        if (block.tab || block.monospace) return false
        val text = block.content.text.trim()
        return text.isNotEmpty() && text.length <= MAX_HEADING_LENGTH && '\n' !in text
    }

    /**
     * Split blocks with the given [heights] into columns at most [columnHeight] tall, [columns] to a
     * page. A block taller than a column gets a column to itself. A block that [keepWithNext] (a
     * heading) moves to the next column with the block after it when that one doesn't fit.
     *
     * @return the pages, each a list of up to [columns] columns of block indexes. The last page can
     * have fewer columns.
     */
    fun paginate(
        heights: List<Int>,
        columnHeight: Int,
        columns: Int,
        keepWithNext: (index: Int) -> Boolean = { false },
    ): List<List<IntRange>> {
        if (heights.isEmpty()) return emptyList()
        if (columnHeight <= 0 || columns < 1) return listOf(listOf(heights.indices))

        val allColumns = mutableListOf<IntRange>()
        var start = 0
        var used = 0
        var i = 0
        while (i < heights.size) {
            val height = heights[i]
            val doesntFit = used + height > columnHeight
            val headingAlone = keepWithNext(i) && i + 1 < heights.size && used + height + heights[i + 1] > columnHeight
            if (i > start && (doesntFit || headingAlone)) {
                // start a new column with this block
                allColumns += start until i
                start = i
                used = 0
                continue
            }
            used += height
            i++
        }
        allColumns += start until heights.size
        return allColumns.chunked(columns)
    }

    /**
     * Where a page turner's forward or back press scrolls to, when the tab is shown in pages
     * starting at [pageTops] (in the order they're shown) and the screen shows from [scrollOffset]:
     * the top of the next page, or of this page or the one before it. Null if there's no page that
     * way, so the press scrolls as it does without columns. A page top within [slop] of
     * [scrollOffset] counts as the page being shown, so a page a few pixels off isn't turned to again.
     */
    fun pageTurnTarget(pageTops: List<Int>, scrollOffset: Int, forward: Boolean, slop: Int = 0): Int? =
        if (forward) {
            pageTops.firstOrNull { it > scrollOffset + slop }
        } else {
            pageTops.lastOrNull { it < scrollOffset - slop }
        }
}
