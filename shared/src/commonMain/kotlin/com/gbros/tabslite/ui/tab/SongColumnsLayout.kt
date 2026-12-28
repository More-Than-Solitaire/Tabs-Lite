package com.gbros.tabslite.ui.tab

import com.gbros.tabslite.data.SongColumns

/**
 * Where a song's columns are, in pixels. The song is one strip that scrolls: each column shows the part of it after the one
 * before, from [overlap] earlier, so a line of lyrics cut at the end of a column is whole at the start of the next.
 */
data class SongColumnsLayout(
    /** How many columns there are, at least 1 */
    val count: Int,
    /** How wide each is */
    val width: Int,
    /** The room between them */
    val gap: Int,
    /** How tall the screen is */
    val height: Int,
    /** Where the columns after the first start, clear of the status bar; the first scrolls up under it */
    val top: Int,
    /** Where the columns before the last end, clear of the navigation bar; the last goes on to the end of the screen */
    val bottom: Int,
    /** How much of the end of a column the next one repeats */
    val overlap: Int,
) {
    /** How much further down the strip each column is than the one before */
    val stride: Int get() = bottom - top - overlap

    /** How much of the strip there is from the top of the first column to the end of the last: what the list that scrolls is as tall as */
    val listHeight: Int get() = (count - 1) * stride + height

    /** How much of the strip can be read at once, clear of the bars: a song this tall fits on the page */
    val readableHeight: Int get() = (count - 1) * stride + bottom - top

    /** Where [column] is from the left */
    fun left(column: Int): Int = column * (width + gap)

    /** The part of the strip [column] shows */
    private fun shown(column: Int): IntRange {
        val offset = column * stride
        return (offset + if (column == 0) 0 else top)..(offset + if (column == count - 1) height else bottom)
    }

    /** The columns that show any of what's [size] tall at [offset] down the strip, from the left; empty if none do */
    fun columnsShowing(offset: Int, size: Int): List<Int> =
        (0 until count).filter { column -> shown(column).let { offset < it.last && offset + size > it.first } }

    /**
     * Of [columnsShowing], the ones to put it in so all of it can be tapped: the last that shows the whole of it, or every one if it's
     * cut in each. The rest only show a picture of it.
     */
    fun columnsHolding(offset: Int, size: Int): List<Int> {
        val showing = columnsShowing(offset, size)
        val whole = showing.lastOrNull { column -> shown(column).let { offset >= it.first && offset + size <= it.last } }
        return if (whole != null) listOf(whole) else showing
    }

    companion object {
        /** The narrowest a column gets, in dp: the tab's top bar needs this for its buttons */
        const val MIN_WIDTH_DP = 296f

        /** The room between columns, in dp */
        const val GAP_DP = 16f

        /** The narrowest column [SongColumns.Auto] picks, in text sizes: about a line of lyrics */
        private const val AUTO_WIDTH_IN_TEXT_SIZES = 20f

        /** How wide a character of a monospace font is, in text sizes */
        private const val MONOSPACE_CHARACTER_WIDTH = 0.6f

        /** The smallest fraction of the user's text size [SongColumns.Auto] lets tablature shrink to */
        private const val AUTO_MIN_TABLATURE_SCALE = 0.75f

        /**
         * How many columns fit in [widthDp] for [chosen], with text [textSizeDp] big and [longestFixedLine] characters in the
         * longest line that can't wrap (0 if there's none), which only [SongColumns.Auto] makes room for
         */
        fun columnCount(chosen: SongColumns, widthDp: Float, textSizeDp: Float, longestFixedLine: Int): Int {
            val narrowest = if (chosen != SongColumns.Auto) MIN_WIDTH_DP else maxOf(
                MIN_WIDTH_DP,
                AUTO_WIDTH_IN_TEXT_SIZES * textSizeDp,
                longestFixedLine * MONOSPACE_CHARACTER_WIDTH * AUTO_MIN_TABLATURE_SCALE * textSizeDp,
            )
            return columnsThatFit(widthDp, narrowest).coerceIn(1, chosen.most)
        }

        /** The most columns the user can pick in [widthDp], however big the text is; at least 1 */
        fun mostColumns(widthDp: Float): Int = columnsThatFit(widthDp, MIN_WIDTH_DP).coerceAtLeast(1)

        /** How many columns at least [narrowest] wide fit in [widthDp], with gaps between them */
        private fun columnsThatFit(widthDp: Float, narrowest: Float): Int = ((widthDp + GAP_DP) / (narrowest + GAP_DP)).toInt()

        /** The width [count] columns need, in dp */
        fun narrowestFor(count: Int): Float = count * (MIN_WIDTH_DP + GAP_DP) - GAP_DP
    }
}
