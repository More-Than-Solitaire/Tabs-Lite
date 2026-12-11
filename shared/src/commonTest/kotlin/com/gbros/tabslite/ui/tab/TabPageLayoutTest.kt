package com.gbros.tabslite.ui.tab

import com.gbros.tabslite.data.TabColumns
import com.gbros.tabslite.data.tab.TabContentBlock
import com.gbros.tabslite.data.tab.TabText
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

class TabPageLayoutTest {
    @Test
    fun phonesKeepTheSystemTextSize() {
        assertEquals(14f, TabPageLayout.defaultFontSize(14f, smallestScreenWidthDp = 411f))
    }

    @Test
    fun tabletsGetBiggerText() {
        val size = TabPageLayout.defaultFontSize(14f, smallestScreenWidthDp = 800f)
        assertTrue(size in 18f..20f, "$size should be between 18 and 20")
    }

    @Test
    fun autoShowsTwoColumnsOnlyOnAWideLandscapeScreen() {
        assertEquals(1, TabColumns.Auto.count(widthDp = 411f, heightDp = 900f))  // phone
        assertEquals(1, TabColumns.Auto.count(widthDp = 900f, heightDp = 411f))  // phone in landscape
        assertEquals(1, TabColumns.Auto.count(widthDp = 800f, heightDp = 1280f))  // tablet in portrait
        assertEquals(2, TabColumns.Auto.count(widthDp = 1280f, heightDp = 800f))  // tablet in landscape
    }

    @Test
    fun twoColumnsNeedATabletWideScreen() {
        assertEquals(1, TabColumns.Two.count(widthDp = 411f, heightDp = 900f))
        assertEquals(1, TabColumns.Two.count(widthDp = 900f, heightDp = 411f))  // phone in landscape
        assertEquals(2, TabColumns.Two.count(widthDp = 800f, heightDp = 1280f))
        assertEquals(1, TabColumns.One.count(widthDp = 1280f, heightDp = 800f))
    }

    @Test
    fun blocksFillEachColumnInOrder() {
        val pages = TabPageLayout.paginate(heights = listOf(40, 40, 40, 40, 40), columnHeight = 100, columns = 2)
        assertEquals(listOf(listOf(0..1, 2..3), listOf(4..4)), pages)
    }

    @Test
    fun aBlockIsNeverSplitBetweenColumns() {
        val heights = listOf(30, 50, 60, 10, 90)
        val pages = TabPageLayout.paginate(heights, columnHeight = 100, columns = 2)
        val columns = pages.flatten()
        // every block is in exactly one column, in order
        assertEquals(heights.indices.toList(), columns.flatMap { it.toList() })
        // and no column is taller than the page unless it's a single block
        columns.forEach { column -> assertTrue(column.count() == 1 || column.sumOf { heights[it] } <= 100) }
    }

    @Test
    fun aBlockTallerThanAColumnGetsAColumnToItself() {
        val pages = TabPageLayout.paginate(heights = listOf(20, 250, 20), columnHeight = 100, columns = 2)
        assertEquals(listOf(listOf(0..0, 1..1), listOf(2..2)), pages)
    }

    @Test
    fun aHeadingMovesToTheNextColumnWithItsBlock() {
        // block 2 is a heading that fits, but the verse after it doesn't
        val heights = listOf(40, 40, 10, 40)
        val pages = TabPageLayout.paginate(heights, columnHeight = 100, columns = 2, keepWithNext = { it == 2 })
        assertEquals(listOf(listOf(0..1, 2..3)), pages)
    }

    @Test
    fun aHeadingAtTheTopOfAColumnStaysThere() {
        val pages = TabPageLayout.paginate(heights = listOf(10, 150), columnHeight = 100, columns = 2, keepWithNext = { it == 0 })
        assertEquals(listOf(listOf(0..0, 1..1)), pages)
    }

    @Test
    fun withoutAKnownHeightEverythingIsOneColumn() {
        assertEquals(listOf(listOf(0..2)), TabPageLayout.paginate(listOf(10, 10, 10), columnHeight = 0, columns = 2))
        assertEquals(emptyList(), TabPageLayout.paginate(emptyList(), columnHeight = 100, columns = 2))
    }

    @Test
    fun shortTextBlocksAreHeadings() {
        assertTrue(TabPageLayout.isHeading(TabContentBlock(TabText("[Chorus]"), tab = false)))
        assertFalse(TabPageLayout.isHeading(TabContentBlock(TabText("Hey there Delilah"), tab = true)))
        assertFalse(TabPageLayout.isHeading(TabContentBlock(TabText("Some notes\nabout the song"), tab = false)))
    }

    @Test
    fun pageTurnsGoToTheNextOrPreviousPage() {
        val tops = listOf(200, 1000, 1800)
        assertEquals(200, TabPageLayout.pageTurnTarget(tops, scrollOffset = 0, forward = true))
        assertEquals(1800, TabPageLayout.pageTurnTarget(tops, scrollOffset = 1000, forward = true))
        assertEquals(200, TabPageLayout.pageTurnTarget(tops, scrollOffset = 1000, forward = false))
        // a page a few pixels off counts as shown
        assertEquals(1800, TabPageLayout.pageTurnTarget(tops, scrollOffset = 998, forward = true, slop = 4))
        assertEquals(200, TabPageLayout.pageTurnTarget(tops, scrollOffset = 1002, forward = false, slop = 4))
        assertNull(TabPageLayout.pageTurnTarget(tops, scrollOffset = 1800, forward = true))
        assertNull(TabPageLayout.pageTurnTarget(tops, scrollOffset = 100, forward = false))
    }
}
