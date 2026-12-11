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
    fun theRailCanBeTwoChordsWideOnATablet() {
        assertEquals(1, TabPageLayout.maxChordRailColumns(smallestScreenWidthDp = 411f))
        assertEquals(2, TabPageLayout.maxChordRailColumns(smallestScreenWidthDp = 800f))
    }

    @Test
    fun theRailIsOneChordWideWhenTheChordsFit() {
        assertEquals(1, TabPageLayout.chordRailColumns(maxColumns = 2, oneColumnHeight = 600, availableHeight = 700))
        assertEquals(1, TabPageLayout.chordRailColumns(maxColumns = 2, oneColumnHeight = 700, availableHeight = 700))
    }

    @Test
    fun theRailIsTwoChordsWideWhenOneColumnDoesNotFit() {
        assertEquals(2, TabPageLayout.chordRailColumns(maxColumns = 2, oneColumnHeight = 900, availableHeight = 700))
        // a phone's rail stays one wide and scrolls
        assertEquals(1, TabPageLayout.chordRailColumns(maxColumns = 1, oneColumnHeight = 900, availableHeight = 700))
    }
}
