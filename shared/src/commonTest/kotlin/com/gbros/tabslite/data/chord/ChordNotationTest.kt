package com.gbros.tabslite.data.chord

import kotlin.test.assertEquals
import kotlin.test.Test

/** Tests of [ChordNotation] */
class ChordNotationTest {
    /** [chord] as German notation shows it */
    private fun german(chord: String) = ChordNotation.German.display(chord)
    /** [chord] as solfège notation shows it */
    private fun solfege(chord: String) = ChordNotation.Solfege.display(chord)

    @Test
    fun englishShowsChordsAsWritten() {
        for (chord in listOf("C", "Bbm7", "A#", "G/B", "N.C.", "")) {
            assertEquals(chord, ChordNotation.English.display(chord))
        }
    }

    @Test
    fun germanWritesBAsH() {
        assertEquals("H", german("B"))
        assertEquals("Hm7", german("Bm7"))
        assertEquals("Hsus4", german("Bsus4"))
    }

    @Test
    fun germanWritesTheNoteBetweenAAndHAsBEitherWay() {
        assertEquals("B", german("Bb"))
        assertEquals("Bm", german("Bbm"))
        assertEquals("B7", german("A#7"))
    }

    @Test
    fun germanLeavesOtherChordsAsWritten() {
        for (chord in listOf("C", "C#m", "Db", "Eb7", "F#", "Ab", "Am", "Cb")) {
            assertEquals(chord, german(chord))
        }
    }

    @Test
    fun solfegeKeepsTheAccidentalAndTheRestOfTheChord() {
        assertEquals("Do", solfege("C"))
        assertEquals("Re", solfege("D"))
        assertEquals("Mim", solfege("Em"))
        assertEquals("Fa#m7", solfege("F#m7"))
        assertEquals("Solmaj7", solfege("Gmaj7"))
        assertEquals("La", solfege("A"))
        assertEquals("Sib", solfege("Bb"))
        assertEquals("Si", solfege("B"))
    }

    @Test
    fun slashChordsConvertTheChordAndTheBassNote() {
        assertEquals("G/H", german("G/B"))
        assertEquals("B/D", german("Bb/D"))
        assertEquals("Sol/Si", solfege("G/B"))
        assertEquals("Rem/Do", solfege("Dm/C"))
    }

    @Test
    fun thingsThatArentChordsAreLeftAlone() {
        for (notation in ChordNotation.entries) {
            assertEquals("N.C.", notation.display("N.C."))
            assertEquals("x", notation.display("x"))
            assertEquals("", notation.display(""))
        }
    }
}
