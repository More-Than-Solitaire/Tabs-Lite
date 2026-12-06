package com.gbros.tabslite.data.chord

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class PianoChordTest {

    /**
     * The note names in the root position voicing of a chord, from low to high (excluding any slash bass)
     */
    private fun notes(chord: String): List<String> {
        val voicing = PianoChord.voicings(chord)?.first()
        assertNotNull("Couldn't parse $chord", voicing)
        return voicing!!.keys.map { PianoChord.noteName(it, useFlats = false) }
    }

    @Test
    fun triads() {
        assertEquals(listOf("C", "E", "G"), notes("C"))
        assertEquals(listOf("A", "C", "E"), notes("Am"))
        assertEquals(listOf("A", "C", "E"), notes("Amin"))
        assertEquals(listOf("A", "C", "E"), notes("A-"))
        assertEquals(listOf("B", "D", "F"), notes("Bdim"))
        assertEquals(listOf("C", "E", "G#"), notes("Caug"))
        assertEquals(listOf("C", "E", "G#"), notes("C+"))
        assertEquals(listOf("D", "G", "A"), notes("Dsus4"))
        assertEquals(listOf("D", "G", "A"), notes("Dsus"))
        assertEquals(listOf("G", "A", "D"), notes("Gsus2"))
        assertEquals(listOf("A", "E"), notes("A5"))
        assertEquals(listOf("C", "E", "G"), notes("Cmaj"))
    }

    @Test
    fun sevenths() {
        assertEquals(listOf("E", "G#", "B", "D"), notes("E7"))
        assertEquals(listOf("F#", "A", "C#", "E"), notes("F#m7"))
        assertEquals(listOf("A#", "D", "F", "A"), notes("Bbmaj7"))
        assertEquals(listOf("A#", "D", "F", "A"), notes("BbM7"))
        assertEquals(listOf("C", "E", "G", "B"), notes("CΔ"))
        assertEquals(listOf("A", "C", "D#", "G"), notes("Am7b5"))
        assertEquals(listOf("B", "D", "F", "A"), notes("Bø"))
        assertEquals(listOf("B", "D", "F", "A"), notes("Bø7"))
        assertEquals(listOf("B", "D", "F", "G#"), notes("Bdim7"))
        assertEquals(listOf("C", "D#", "G", "B"), notes("CmMaj7"))
        assertEquals(listOf("C", "D#", "G", "B"), notes("Cm(maj7)"))
        assertEquals(listOf("G", "C", "D", "F"), notes("G7sus4"))
        assertEquals(listOf("C", "E", "G#", "A#"), notes("C7#5"))
        assertEquals(listOf("C", "E", "G#", "A#"), notes("Caug7"))
    }

    @Test
    fun sixthsAndAddedNotes() {
        assertEquals(listOf("C", "E", "G", "A"), notes("C6"))
        assertEquals(listOf("A", "C", "E", "F#"), notes("Am6"))
        assertEquals(listOf("C", "E", "G", "D"), notes("Cadd9"))
        assertEquals(listOf("C", "D", "E", "G"), notes("Cadd2"))
        assertEquals(listOf("C", "D#", "G", "D"), notes("Cmadd9"))
        assertEquals(listOf("C", "E", "G", "A", "D"), notes("C6/9"))
        assertEquals(listOf("C", "E", "G", "A", "D"), notes("C69"))
    }

    @Test
    fun extendedChords() {
        assertEquals(listOf("D", "F#", "A", "C", "E"), notes("D9"))
        assertEquals(listOf("C", "E", "G", "B", "D"), notes("Cmaj9"))
        assertEquals(listOf("A", "C", "E", "G", "B"), notes("Am9"))
        assertEquals(listOf("G", "B", "D", "F", "A", "E"), notes("G13"))
        assertEquals(listOf("C", "E", "G", "A#", "D#"), notes("C7#9"))
        assertEquals(listOf("C", "E", "G", "A#", "C#"), notes("C7b9"))
        assertEquals(listOf("C", "E", "G", "A#", "D", "F"), notes("C11"))
    }

    @Test
    fun slashChords() {
        val gOverB = PianoChord.voicings("G/B")!!
        // the bass is below every chord key
        gOverB.forEach { voicing ->
            assertEquals(11, voicing.bassKey)
            assertTrue(voicing.keys.all { it > voicing.bassKey!! })
        }
        // the inversion that starts on the bass note comes first
        assertEquals("B", PianoChord.noteName(gOverB.first().keys.first(), useFlats = false))
        assertEquals(1, gOverB.first().inversion)

        val dOverFSharp = PianoChord.voicings("D/F#")!!
        assertEquals(6, dOverFSharp.first().bassKey)

        // a bass note that isn't in the chord keeps root position first
        val cOverBb = PianoChord.voicings("C/Bb")!!
        assertEquals(10, cOverBb.first().bassKey)
        assertEquals(0, cOverBb.first().inversion)
    }

    @Test
    fun flatsAndSharpsGiveTheSameKeys() {
        assertEquals(PianoChord.voicings("Bbm")!!.map { it.keys }, PianoChord.voicings("A#m")!!.map { it.keys })
        assertEquals(PianoChord.voicings("Gb7")!!.map { it.keys }, PianoChord.voicings("F#7")!!.map { it.keys })
        assertEquals(listOf("Bb", "Db", "F"), PianoChord.voicings("A#m")!!.first().keys.map { PianoChord.noteName(it, useFlats = true) })
    }

    @Test
    fun inversions() {
        val c = PianoChord.voicings("C")!!
        assertEquals(listOf(0, 1, 2), c.map { it.inversion })
        assertEquals(listOf(0, 4, 7), c[0].keys)
        assertEquals(listOf(4, 7, 12), c[1].keys)
        assertEquals(listOf(7, 12, 16), c[2].keys)

        assertEquals(4, PianoChord.voicings("Am7")!!.size)
        // big extended chords only get root position
        assertEquals(1, PianoChord.voicings("D9")!!.size)
    }

    @Test
    fun keysAreAscendingAndStartInTheFirstOctave() {
        val chords = listOf("C", "B", "Am7", "G#m7b5", "Bmaj7", "B13", "G/B", "F#/A#", "Ebadd9", "Bbsus2")
        for (chord in chords) {
            for (voicing in PianoChord.voicings(chord)!!) {
                assertEquals("$chord keys should be ascending", voicing.keys.sorted(), voicing.keys)
                assertTrue("$chord should start in the first octave", voicing.allKeys.min() in 0..11)
                assertTrue("$chord shouldn't need more than 3 octaves", voicing.allKeys.max() < 36)
            }
        }
    }

    @Test
    fun unknownChordsReturnNull() {
        assertNull(PianoChord.voicings(""))
        assertNull(PianoChord.voicings("N.C."))
        assertNull(PianoChord.voicings("x"))
        assertNull(PianoChord.voicings("Hm"))
        assertNull(PianoChord.voicings("Cfoo"))
        assertNull(PianoChord.voicings("C/"))
        assertNull(PianoChord.voicings("C/X"))
        assertNull(PianoChord.voicings("C/Bm"))
    }
}
