package com.gbros.tabslite.ui.tab

import com.gbros.tabslite.data.tab.TabSettings
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/** Tests of [TabPageLayout] */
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

    @Test
    fun theRailCanBeAsWideAsFits() {
        // three chords and the two gaps between them take 286
        assertEquals(3, TabPageLayout.widestChordRail(availableWidth = 286f, chordWidth = 90f, gap = 8f, chordCount = 10))
        assertEquals(2, TabPageLayout.widestChordRail(availableWidth = 285f, chordWidth = 90f, gap = 8f, chordCount = 10))
        assertEquals(1, TabPageLayout.widestChordRail(availableWidth = 50f, chordWidth = 90f, gap = 8f, chordCount = 10))
    }

    @Test
    fun theRailIsNeverWiderThanItsChords() {
        assertEquals(2, TabPageLayout.widestChordRail(availableWidth = 600f, chordWidth = 90f, gap = 8f, chordCount = 2))
        assertEquals(1, TabPageLayout.widestChordRail(availableWidth = 600f, chordWidth = 90f, gap = 8f, chordCount = 0))
    }

    @Test
    fun draggingTheRailSnapsToWholeChords() {
        fun drag(distance: Float) = TabPageLayout.draggedChordRailColumns(startColumns = 2, distance = distance, columnWidth = 100f, widest = 4)
        assertEquals(2, drag(40f))
        assertEquals(3, drag(60f))
        assertEquals(1, drag(-60f))
        // shut, past the last chord, and no wider than the widest that fits
        assertEquals(0, drag(-160f))
        assertEquals(0, drag(-500f))
        assertEquals(4, drag(500f))
    }

    @Test
    fun portraitChordsCanBeAsTallAsFits() {
        // three 128dp rows with 8dp gaps need 400dp
        assertEquals(3, TabPageLayout.tallestPinnedChords(availableHeight = 400f, rowHeight = 128f, gap = 8f, chordCount = 10))
        assertEquals(2, TabPageLayout.tallestPinnedChords(availableHeight = 399f, rowHeight = 128f, gap = 8f, chordCount = 10))
        assertEquals(2, TabPageLayout.tallestPinnedChords(availableHeight = 1000f, rowHeight = 128f, gap = 8f, chordCount = 2))
        assertEquals(1, TabPageLayout.tallestPinnedChords(availableHeight = 50f, rowHeight = 128f, gap = 8f, chordCount = 10))
    }

    @Test
    fun portraitRowsShareTheChordsOut() {
        assertEquals(10, TabPageLayout.pinnedChordsPerRow(rows = 1, chordCount = 10))
        assertEquals(5, TabPageLayout.pinnedChordsPerRow(rows = 2, chordCount = 10))
        assertEquals(4, TabPageLayout.pinnedChordsPerRow(rows = 3, chordCount = 10))
        assertEquals(1, TabPageLayout.pinnedChordsPerRow(rows = 3, chordCount = 0))
    }

    @Test
    fun draggingPortraitChordsSnapsToWholeRowsAndShut() {
        fun drag(distance: Float) = TabPageLayout.draggedPinnedChordRows(startRows = 1, distance = distance, rowHeight = 100f, tallest = 3)
        assertEquals(1, drag(40f))
        assertEquals(2, drag(60f))
        assertEquals(0, drag(-60f))
        assertEquals(3, drag(500f))
    }

    @Test
    fun theLargestTextThatFitsIsFound() {
        val size = TabPageLayout.largestTextSize { it <= 17.3f }!!
        assertTrue(size <= 17.3f && size > 17.1f, "was $size")
        assertEquals(TabSettings.FONT_SIZES_SP.endInclusive, TabPageLayout.largestTextSize { true })
        assertEquals(null, TabPageLayout.largestTextSize { false })
        assertTrue(TabPageLayout.largestTextSize { it <= TabSettings.FONT_SIZES_SP.start }!! >= TabSettings.FONT_SIZES_SP.start)
    }
}
