package com.gbros.tabslite.ui.tab

import kotlin.test.Test
import kotlin.test.assertEquals

class RoomForChordsTest {
    /** A monospace font: every character 10 wide; each chord 10 per letter of its name */
    private fun room(text: String, vararg chords: Pair<Int, String>) = roomForChords(
        text = text,
        chordColumns = chords.map { it.first },
        chordWidths = chords.map { it.second.length * 10 },
        textWidth = { start, end -> (end - start) * 10 },
        gap = 10,
    )

    @Test
    fun chordsThatFitTheirWordNeedNoRoom() {
        assertEquals(emptyMap(), room("you should", 1 to "G"))
    }

    @Test
    fun crowdedChordsWidenTheSpaceAfterTheirWord() {
        // Em over "a" ends at 90, so G moves to 100 and ends at 110; with a gap that's 20 past "wonderwall"
        assertEquals(mapOf(13 to 20), room("my wonderwall now", 10 to "Em", 11 to "G"))
    }

    @Test
    fun aWordAtTheEndOfTheLineHasNoSpaceToWiden() {
        assertEquals(emptyMap(), room("my wonderwall", 10 to "Em", 11 to "G"))
    }

    @Test
    fun eachChordOverSpacesGetsRoomInItsOwnSpaces() {
        // a chords-only line: Em7 needs 40 with its gap over two spaces (20)
        assertEquals(mapOf(1 to 20), room("    ", 0 to "Em7", 2 to "G"))
    }

    @Test
    fun roomAddsUpOnASpaceAfterACrowdedWordThatHasAChordOfItsOwn() {
        // "wal{Cadd9}l{Em7}{G}": Cadd9 runs 50 past "wall" (with its gap), and Em7 needs 30 more than its space
        assertEquals(mapOf(4 to 80, 5 to 10), room("wall  ", 3 to "Cadd9", 4 to "Em7", 5 to "G"))
    }
}
