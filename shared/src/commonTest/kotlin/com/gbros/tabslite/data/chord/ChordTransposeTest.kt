package com.gbros.tabslite.data.chord

import kotlin.test.assertEquals
import kotlin.test.Test

class ChordTransposeTest {
    private fun up(chord: String, halfSteps: Int, flats: Boolean = false) = Chord.transposeChord(chord, halfSteps, flats)

    @Test
    fun transposingMovesTheRootAndKeepsTheKindOfChord() {
        assertEquals("D", up("C", 2))
        assertEquals("Bm", up("Am", 2))
        assertEquals("A7", up("G7", 2))
        assertEquals("Esus4", up("Dsus4", 2))
        assertEquals("F#maj7", up("Emaj7", 2))
        assertEquals("Gm7b5", up("F#m7b5", 1))
        assertEquals("Cadd9", up("Dadd9", -2))
    }

    @Test
    fun slashChordsMoveBothTheChordAndTheBassNote() {
        assertEquals("A/C#", up("G/B", 2))
        assertEquals("C/E", up("D/F#", -2))
        assertEquals("Bb/D", up("Ab/C", 2, flats = true))
    }

    @Test
    fun enharmonicRootsMoveFromTheirPitch() {
        assertEquals("C", up("Cb", 1))
        assertEquals("A#m", up("Cbm", -1))
        assertEquals("F", up("Fb", 1))
        assertEquals("Eb7", up("Fb7", -1, flats = true))
        assertEquals("F#", up("E#", 1))
        assertEquals("E", up("E#", -1))
        assertEquals("C#", up("B#", 1))
        assertEquals("G/B", up("G#/B#", -1))
        assertEquals("D", up("B#", 2))
    }

    @Test
    fun aGermanHIsReadAsB() {
        assertEquals("B", up("H", 0))
        assertEquals("Bm7", up("Hm7", 0))
        assertEquals("Cm7", up("Hm7", 1))
        assertEquals("G/B", up("G/H", 0))
        // a written B stays B
        assertEquals("B", up("B", 0))
    }

    @Test
    fun transposingWrapsAroundTheOctave() {
        assertEquals("B", up("C", -1))
        assertEquals("C", up("A", 3))
        assertEquals("G#m", up("Am", -1))
    }

    @Test
    fun twelveHalfStepsEitherWayIsTheSameChord() {
        val sharps = listOf("C", "C#", "D", "D#", "E", "F", "F#", "G", "G#", "A", "A#", "B")
        val flats = listOf("C", "Db", "D", "Eb", "E", "F", "Gb", "G", "Ab", "A", "Bb", "B")
        for (root in sharps) {
            assertEquals(root + "m7", up(root + "m7", 12))
            assertEquals(root + "m7", up(root + "m7", -12))
        }
        for (root in flats) {
            assertEquals(root + "m7", up(root + "m7", 12, flats = true))
            assertEquals(root + "m7", up(root + "m7", -12, flats = true))
        }
    }

    @Test
    fun flatsModeSpellsEveryBlackKeyAsAFlat() {
        assertEquals(listOf("Db", "Eb", "Gb", "Ab", "Bb"), listOf("C", "D", "F", "G", "A").map { up(it, 1, flats = true) })
    }

    @Test
    fun sharpsModeSpellsEveryBlackKeyAsASharp() {
        assertEquals(listOf("C#", "D#", "F#", "G#", "A#"), listOf("C", "D", "F", "G", "A").map { up(it, 1, flats = false) })
    }

    @Test
    fun switchingBetweenFlatsAndSharpsRespellsChordsWithoutTransposingThem() {
        assertEquals("A#m7", up("Bbm7", 0, flats = false))
        assertEquals("Db", up("C#", 0, flats = true))
        assertEquals("G/Gb", up("G/F#", 0, flats = true))
        assertEquals("E", up("E", 0, flats = true))
    }

    @Test
    fun textThatIsNotAChordIsLeftAlone() {
        assertEquals("N.C.", up("N.C.", 2))
        assertEquals("x", up("x", -3))
    }
}
