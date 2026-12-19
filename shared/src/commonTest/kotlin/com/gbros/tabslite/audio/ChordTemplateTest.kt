package com.gbros.tabslite.audio

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/** Tests of [ChordTemplate] */
class ChordTemplateTest {
    /** The pitch classes of the notes named in [notes] (C = 0, sharps only) */
    private fun pcs(vararg notes: String): Set<Int> =
        notes.map { listOf("C", "C#", "D", "D#", "E", "F", "F#", "G", "G#", "A", "A#", "B").indexOf(it) }.toSet()

    /** Which of [notes] are added to the triad of the chord with [root] */
    private fun extensions(root: String, vararg notes: String): Set<Int> {
        val chord = pcs(*notes)
        val rootPc = pcs(root).single()
        return chord.filter { ChordTemplate.isExtension(it, chord, rootPc) }.toSet()
    }

    @Test
    fun addedNotesAreExtensions() {
        assertEquals(pcs("F", "A"), extensions("G", "G", "B", "D", "F", "A"), "G9")
        assertEquals(pcs("E"), extensions("G", "G", "B", "D", "E"), "G6")
        assertEquals(pcs("D"), extensions("C", "C", "E", "G", "D"), "Cadd9")
    }

    @Test
    fun triadsOfSusDiminishedAndAugmentedChordsAreNot() {
        assertEquals(emptySet(), extensions("G", "G", "C", "D"), "Gsus4")
        assertEquals(emptySet(), extensions("D", "D", "E", "A"), "Dsus2")
        assertEquals(emptySet(), extensions("B", "B", "D", "F"), "Bdim")
        assertEquals(emptySet(), extensions("C", "C", "E", "G#"), "Caug")
        assertEquals(pcs("A#"), extensions("C", "C", "E", "F#", "A#"), "C7b5: the b5 is its fifth")
    }

    @Test
    fun aPlainTriadStillMatchesTheWrittenExtendedChordOverOthers() {
        // the player plays G where the tab says G9, in a song that also has Bm
        val heard = ChordTemplate.of(pcs("G", "B", "D"), 7, null)
        val g9 = ChordTemplate.of(pcs("G", "B", "D", "F", "A"), 7, null)
        val bm = ChordTemplate.of(pcs("B", "D", "F#"), 11, null)
        assertTrue(ChordTemplate.match(heard, g9) > ChordTemplate.match(heard, bm))
    }
}
