package com.gbros.tabslite.ui.tab

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

/** Tests of [scrollProgress], [itemForProgress] and content positions ([contentPosition]) */
class TabRemoteStateTest {
    @Test
    fun progressRunsFromTopToBottom() {
        assertEquals(0f, scrollProgress(0, 3, 21))
        assertEquals(0.5f, scrollProgress(10, 13, 21))
        // once the last item is on screen the tab is at its end, even if it's not the first item
        assertEquals(1f, scrollProgress(17, 20, 21))
    }

    @Test
    fun anEmptyOrSingleItemTabHasNoProgress() {
        assertEquals(0f, scrollProgress(0, 0, 0))
        assertEquals(0f, scrollProgress(0, 0, 1))
    }

    @Test
    fun seekingGoesToTheMatchingItem() {
        assertEquals(0, itemForProgress(0f, 21))
        assertEquals(10, itemForProgress(0.5f, 21))
        assertEquals(20, itemForProgress(1f, 21))
        assertEquals(20, itemForProgress(7f, 21))
        assertEquals(0, itemForProgress(0.5f, 1))
    }

    /** A header (item 0), then blocks of 100 px from item 1, scrolled so the top of the view is 30 px into item 2 */
    private val shown = listOf(ShownItem(2, -30, 100), ShownItem(3, 70, 100), ShownItem(4, 170, 200))

    @Test
    fun aPositionIsTheBlockAndHowFarThroughItIs() {
        assertEquals(1.3f, contentPosition(shown, atPx = 0, firstBlockItemIndex = 1)!!, 0.001f)
        assertEquals(3.25f, contentPosition(shown, atPx = 220, firstBlockItemIndex = 1)!!, 0.001f)
    }

    @Test
    fun theHeaderIsBeforeTheContent() {
        assertEquals(-0.5f, contentPosition(listOf(ShownItem(0, -50, 100), ShownItem(1, 50, 100)), atPx = 0, firstBlockItemIndex = 1)!!, 0.001f)
        assertEquals(0, itemIndexForPosition(-0.5f, firstBlockItemIndex = 1))
    }

    @Test
    fun theCoveredItemIsSkipped() {
        val items = listOf(ShownItem(1, 0, 80), ShownItem(3, 40, 100))
        assertEquals(1.4f, contentPosition(items, atPx = 80, firstBlockItemIndex = 2, coveredIndex = 1)!!, 0.001f)
    }

    @Test
    fun nothingAtTheLineHasNoPosition() {
        assertNull(contentPosition(emptyList(), atPx = 0, firstBlockItemIndex = 1))
    }

    @Test
    fun scrollingToAPositionShownLinesItUp() {
        val position = contentPosition(shown, atPx = 0, firstBlockItemIndex = 1)!!
        assertEquals(0f, scrollDeltaToPosition(position, shown, atPx = 0, firstBlockItemIndex = 1)!!, 0.01f)
        assertEquals(120f, scrollDeltaToPosition(3.25f, shown, atPx = 100, firstBlockItemIndex = 1)!!, 0.01f)
    }

    @Test
    fun aPositionNotShownNeedsItsItemFirst() {
        assertNull(scrollDeltaToPosition(9.5f, shown, atPx = 0, firstBlockItemIndex = 1))
        assertEquals(10, itemIndexForPosition(9.5f, firstBlockItemIndex = 1))
    }

    @Test
    fun aTvThatCountsTo11IsShownAsThisPhoneCounts() {
        assertEquals(-1, tvTranspose(11, here = -1))
        assertEquals(3, tvTranspose(3, here = 0))
        // another tab than this phone's
        assertEquals(11, tvTranspose(11, here = null))
    }
}
