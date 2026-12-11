package com.gbros.tabslite.ui.tab

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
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
    fun pinnedChordsGoDownTheSideInLandscape() {
        assertTrue(TabPageLayout.chordsInRail(widthDp = 900f, heightDp = 411f))  // phone in landscape
        assertTrue(TabPageLayout.chordsInRail(widthDp = 1280f, heightDp = 800f))  // tablet in landscape
        assertFalse(TabPageLayout.chordsInRail(widthDp = 411f, heightDp = 900f))  // phone in portrait
        assertFalse(TabPageLayout.chordsInRail(widthDp = 800f, heightDp = 1280f))  // tablet in portrait
    }

    @Test
    fun theRailIsTwoChordsWideOnATablet() {
        assertEquals(1, TabPageLayout.chordRailColumns(smallestScreenWidthDp = 411f))
        assertEquals(2, TabPageLayout.chordRailColumns(smallestScreenWidthDp = 800f))
    }
}
