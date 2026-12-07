package com.gbros.tabslite.view.tabview

import org.junit.Assert.assertArrayEquals
import org.junit.Test

class ChordPlacementTest {
    @Test
    fun chordsThatFitStayOverTheirLetters() {
        val slots = listOf(ChordSlot(0, 10, 30), ChordSlot(0, 100, 30), ChordSlot(1, 0, 30))
        assertArrayEquals(intArrayOf(10, 100, 0), placeChords(slots, maxWidth = 200, gap = 16))
    }

    @Test
    fun closeChordsArePushedRight() {
        val slots = listOf(ChordSlot(0, 10, 30), ChordSlot(0, 20, 30))
        assertArrayEquals(intArrayOf(10, 56), placeChords(slots, maxWidth = 200, gap = 16))
    }

    @Test
    fun chordPastTheEdgeIsPulledBackAndEarlierChordsMakeRoom() {
        // pushed right these would be at 150, 196 and 242, ending at 292
        val slots = listOf(ChordSlot(0, 150, 30), ChordSlot(0, 160, 30), ChordSlot(0, 170, 50))
        val xs = placeChords(slots, maxWidth = 250, gap = 16)
        assertArrayEquals(intArrayOf(108, 154, 200), xs)
    }

    @Test
    fun onlyChordsThatNeedToMoveAreMoved() {
        val slots = listOf(ChordSlot(0, 0, 30), ChordSlot(0, 180, 30), ChordSlot(0, 190, 30))
        // the first chord is far enough away to stay put
        assertArrayEquals(intArrayOf(0, 144, 190), placeChords(slots, maxWidth = 220, gap = 16))
    }

    @Test
    fun eachLineIsPlacedOnItsOwn() {
        val slots = listOf(ChordSlot(0, 190, 30), ChordSlot(1, 190, 30))
        assertArrayEquals(intArrayOf(170, 170), placeChords(slots, maxWidth = 200, gap = 16))
    }

    @Test
    fun chordsWiderThanTheLineNeverGoPastEitherEdge() {
        val slots = listOf(ChordSlot(0, 0, 60), ChordSlot(0, 10, 60))
        assertArrayEquals(intArrayOf(0, 40), placeChords(slots, maxWidth = 100, gap = 16))
    }

    @Test
    fun withoutAWidthLimitChordsAreOnlyPushedRight() {
        val slots = listOf(ChordSlot(0, 150, 30), ChordSlot(0, 160, 50))
        assertArrayEquals(intArrayOf(150, 196), placeChords(slots, maxWidth = null, gap = 16))
    }
}
