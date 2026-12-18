package com.gbros.tabslite.ui.tab

import kotlin.test.Test
import kotlin.test.assertEquals

/** Tests of [roomForChords] */
class RoomForChordsTest {
    /** A monospace font: every character 10 wide; each chord 10 per letter of its name */
    private fun room(text: String, vararg chords: Pair<Int, String>) = roomForChords(
        text = text,
        chordColumns = chords.map { it.first },
        chordWidths = chords.map { it.second.length * 10 },
        letterLeft = { it * 10 },
        gap = 10,
    )

    @Test
    fun chordsThatFitTheirWordNeedNoRoom() {
        assertEquals(emptyMap(), room("you should", 1 to "G"))
    }

    @Test
    fun aChordReachesOverWordsWithNoChordWithoutMovingThem() {
        // Am/E ends at 40, over "walk": the next chord is far enough along
        assertEquals(emptyMap(), room("I walk the line", 0 to "Am/E", 11 to "G"))
        assertEquals(emptyMap(), room("to be alone", 0 to "Cmaj7"))
    }

    @Test
    fun lyricsMoveOnlyAsFarAsTheNextChordNeeds() {
        // Am/E ends at 40, so G can start at 50 but its letter is at 20
        assertEquals(mapOf(1 to 30), room("I walk", 0 to "Am/E", 2 to "G"))
        // the same chord two words along is at 40, so only 10 is missing, in the space just before it
        assertEquals(mapOf(3 to 10), room("I a walk", 0 to "Am/E", 4 to "G"))
    }

    @Test
    fun crowdedChordsInAWordMakeRoomBeforeTheNextChord() {
        // Em over "a" ends at 120, so G moves to 130 and ends at 140; C needs 150 and its letter is at 140
        assertEquals(mapOf(13 to 10), room("my wonderwall now", 10 to "Em", 11 to "G", 14 to "C"))
        assertEquals(emptyMap(), room("my wonderwall now", 10 to "Em", 11 to "G"))
    }

    @Test
    fun roomAlreadyAddedMovesTheChordsAfterIt() {
        // the 30 added before "b" also moves "c", which then needs only 10 more to clear Em
        assertEquals(mapOf(1 to 30, 3 to 10), room("a b c", 0 to "Am/E", 2 to "Em", 4 to "C"))
    }

    @Test
    fun eachChordOverSpacesGetsRoomInItsOwnSpaces() {
        // a chords-only line: Em7 needs 40 with its gap over two spaces (20)
        assertEquals(mapOf(1 to 20), room("    ", 0 to "Em7", 2 to "G"))
    }

    @Test
    fun chordsAfterTheLastWordGetRoomInTheirSpacesThatDontBreak() {
        // "sight" then a non-breaking space under each chord with no letter of its own: E7 starts at 50, A7 needs 80
        assertEquals(mapOf(5 to 20), room("sight\u00A0\u00A0", 0 to "B7", 5 to "E7", 6 to "A7"))
    }

    @Test
    fun aChordPushedPastItsWordTakesTheWordsAfterItAlong() {
        // Gsus2 ends at 60, so G moves from the space at 20 to 70, and "ya" stays one space after it
        assertEquals(mapOf(2 to 50), room("do ya", 1 to "Gsus2", 2 to "G"))
        // G moves from 20 to 60, past the end of "all" at 30
        assertEquals(mapOf(3 to 30), room("all now", 1 to "Am/E", 2 to "G"))
    }

    @Test
    fun roomAddsUpOnASpaceWithAPushedChordBeforeAnotherChord() {
        // Cadd9 ends at 80, so Em7 moves to 90 (50 more) and ends at 120; G then needs 30 more to get to 130
        assertEquals(mapOf(4 to 80), room("wall  ", 3 to "Cadd9", 4 to "Em7", 5 to "G"))
    }

    @Test
    fun roomAfterAPushedChordDoesNotMoveAChordOnThatSpace() {
        // G moves to 60 and ends at 70, widening the space after "all"; C is on that space, so it moves to 80 itself
        assertEquals(mapOf(3 to 50), room("all now", 1 to "Am/E", 2 to "G", 3 to "C"))
    }
}
