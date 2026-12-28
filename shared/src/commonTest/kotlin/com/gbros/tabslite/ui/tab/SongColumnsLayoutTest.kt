package com.gbros.tabslite.ui.tab

import com.gbros.tabslite.data.SongColumns
import kotlin.test.Test
import kotlin.test.assertEquals

/** Tests of [SongColumnsLayout] */
class SongColumnsLayoutTest {
    /** Two columns on a screen 360 tall with a 24 status bar and a 16 navigation bar */
    private val two = SongColumnsLayout(count = 2, width = 300, gap = 16, height = 360, top = 24, bottom = 344, overlap = 50)

    /** The columns that fit for [chosen] on a phone in landscape with its chords pinned, unless it's [widthDp] wide */
    private fun count(chosen: SongColumns, widthDp: Float = 680f, textSizeDp: Float = 16f, longestFixedLine: Int = 0) =
        SongColumnsLayout.columnCount(chosen, widthDp, textSizeDp, longestFixedLine)

    @Test
    fun oneColumnIsTheWholeScreen() {
        val one = two.copy(count = 1)
        assertEquals(360, one.listHeight)
        assertEquals(listOf(0), one.columnsHolding(offset = 340, size = 100))
    }

    @Test
    fun theNextColumnStartsALineBeforeTheEndOfTheLast() {
        // the first ends at 344, and the second starts at 24 on the screen
        assertEquals(270, two.stride)
        assertEquals(344 - 50, two.stride + two.top)
        assertEquals(270 + 360, two.listHeight)
        assertEquals(316, two.left(1))
    }

    @Test
    fun aLineCutAtTheEndOfAColumnIsHeldByTheNext() {
        assertEquals(listOf(0, 1), two.columnsShowing(offset = 320, size = 48))
        assertEquals(listOf(1), two.columnsHolding(offset = 320, size = 48))
    }

    @Test
    fun whatIsInOneColumnIsOnlyThere() {
        assertEquals(listOf(0), two.columnsHolding(offset = 100, size = 48))
        assertEquals(listOf(1), two.columnsHolding(offset = 500, size = 48))
        assertEquals(emptyList(), two.columnsShowing(offset = 700, size = 48))
    }

    @Test
    fun whatIsCutInEveryColumnIsHeldByEach() {
        assertEquals(listOf(0, 1), two.columnsHolding(offset = 200, size = 300))
        assertEquals(listOf(0, 1, 2), two.copy(count = 3).columnsHolding(offset = -100, size = 2000))
    }

    @Test
    fun aPhoneInLandscapeFitsTwoColumns() {
        assertEquals(1, count(SongColumns.One))
        assertEquals(2, count(SongColumns.Two))
        assertEquals(2, count(SongColumns.Three))
        assertEquals(2, count(SongColumns.Auto))
        assertEquals(1, count(SongColumns.Two, widthDp = 480f))
    }

    @Test
    fun autoUsesFewerColumnsForBiggerText() {
        assertEquals(3, count(SongColumns.Auto, widthDp = 1200f))
        assertEquals(2, count(SongColumns.Auto, widthDp = 1200f, textSizeDp = 21f))
        assertEquals(1, count(SongColumns.Auto, widthDp = 1200f, textSizeDp = 36f))
        assertEquals(3, count(SongColumns.Three, widthDp = 1200f, textSizeDp = 36f))
    }

    @Test
    fun onlyAutoMakesRoomForWideTablature() {
        assertEquals(2, count(SongColumns.Auto, longestFixedLine = 40))
        assertEquals(1, count(SongColumns.Auto, longestFixedLine = 70))
        assertEquals(2, count(SongColumns.Two, longestFixedLine = 70))
    }

    @Test
    fun theWidthDecidesHowManyCanBePicked() {
        assertEquals(1, SongColumnsLayout.mostColumns(100f))
        assertEquals(1, SongColumnsLayout.mostColumns(400f))  // phone in portrait
        assertEquals(2, SongColumnsLayout.mostColumns(SongColumnsLayout.narrowestFor(2)))
        assertEquals(2, SongColumnsLayout.mostColumns(768f))  // tablet in portrait
        assertEquals(3, SongColumnsLayout.mostColumns(SongColumnsLayout.narrowestFor(3)))
    }

    @Test
    fun allTheColumnsCanBeReadClearOfTheBars() {
        assertEquals(320, two.copy(count = 1).readableHeight)
        // the second repeats a line of the first
        assertEquals(320 + 270, two.readableHeight)
    }
}
