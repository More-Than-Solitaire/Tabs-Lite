package com.gbros.tabslite.ui.tab

import kotlin.test.assertContentEquals
import kotlin.test.Test

/** Tests of [placeChords] */
class ChordPlacementTest {
    @Test
    fun chordsThatFitStayOverTheirLetters() {
        val slots = listOf(ChordSlot(0, 10, 30), ChordSlot(0, 100, 30), ChordSlot(1, 0, 30))
        assertContentEquals(intArrayOf(10, 100, 0), placeChords(slots, maxWidth = 200, gap = 16))
    }

    @Test
    fun closeChordsArePushedRight() {
        val slots = listOf(ChordSlot(0, 10, 30), ChordSlot(0, 20, 30))
        assertContentEquals(intArrayOf(10, 56), placeChords(slots, maxWidth = 200, gap = 16))
    }

    @Test
    fun chordPastTheEdgeIsPulledBackAndEarlierChordsMakeRoom() {
        // pushed right these would be at 150, 196 and 242, ending at 292
        val slots = listOf(ChordSlot(0, 150, 30), ChordSlot(0, 160, 30), ChordSlot(0, 170, 50))
        val xs = placeChords(slots, maxWidth = 250, gap = 16)
        assertContentEquals(intArrayOf(108, 154, 200), xs)
    }

    @Test
    fun onlyChordsThatNeedToMoveAreMoved() {
        val slots = listOf(ChordSlot(0, 0, 30), ChordSlot(0, 180, 30), ChordSlot(0, 190, 30))
        // the first chord is far enough away to stay put
        assertContentEquals(intArrayOf(0, 144, 190), placeChords(slots, maxWidth = 220, gap = 16))
    }

    @Test
    fun eachLineIsPlacedOnItsOwn() {
        val slots = listOf(ChordSlot(0, 190, 30), ChordSlot(1, 190, 30))
        assertContentEquals(intArrayOf(170, 170), placeChords(slots, maxWidth = 200, gap = 16))
    }

    @Test
    fun chordsWiderThanTheLineNeverGoPastEitherEdge() {
        val slots = listOf(ChordSlot(0, 0, 60), ChordSlot(0, 10, 60))
        assertContentEquals(intArrayOf(0, 40), placeChords(slots, maxWidth = 100, gap = 16))
    }

    @Test
    fun withoutAWidthLimitChordsAreOnlyPushedRight() {
        val slots = listOf(ChordSlot(0, 150, 30), ChordSlot(0, 160, 50))
        assertContentEquals(intArrayOf(150, 196), placeChords(slots, maxWidth = null, gap = 16))
    }
}
