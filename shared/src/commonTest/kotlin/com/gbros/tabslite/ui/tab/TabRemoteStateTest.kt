package com.gbros.tabslite.ui.tab

import kotlin.test.Test
import kotlin.test.assertEquals

/** Tests of [scrollProgress] and [itemForProgress] */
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
}
