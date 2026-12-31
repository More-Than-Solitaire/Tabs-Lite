package com.gbros.tabslite.data.tab

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** Tests of [KeyCalculator], [ChordKeys] and [MusicalKey] */
class KeyCalculatorTest {
    /** The markup of a song with these [chords], where `G*3` is a G played three times */
    private fun song(chords: String) = chords.split(' ').joinToString("") { chord ->
        "{ch:${chord.substringBefore('*')}}la ".repeat(chord.substringAfter('*', "1").toInt())
    }

    /** The calculator for a song with these [chords] */
    private fun calculator(chords: String, key: String = "", capo: Int = 0, transpose: Int = 0) =
        assertNotNull(KeyCalculator.of(song(chords), key, capo, transpose, useFlats = true))

    /** The key called [name] */
    private fun key(name: String) = assertNotNull(MusicalKey.parse(name))

    /** The key these [chords] fit best */
    private fun best(chords: String) = assertNotNull(ChordKeys.of(song(chords))).best

    @Test
    fun keyNamesAreRead() {
        assertEquals(MusicalKey(10, isMinor = false), key("Bb"))
        assertEquals(MusicalKey(6, isMinor = true), key(" F#m "))
        assertEquals(key("Am"), key("A minor"))
        assertEquals(key("C"), key("C Major"))
        assertEquals(key("B"), key("H"))
        for (name in listOf("", "?", "C7", "Drop D")) assertNull(MusicalKey.parse(name), name)
    }

    @Test
    fun relativeKeysHaveTheSameNotes() {
        assertEquals(key("Am"), key("C").relative)
        assertEquals(key("C"), key("Am").relative)
        assertTrue(key("G").hasSameNotesAs(key("Em")))
        assertFalse(key("G").hasSameNotesAs(key("Gm")))
    }

    @Test
    fun theChordsTellTheKey() {
        assertEquals(key("G"), best("G D Em C G D C G"))
        assertEquals(key("C"), best("C G Am F C G F C"))
        assertEquals(key("Bb"), best("Bb F Gm Eb Bb"))
        // a blues, whose chords are all sevenths
        assertEquals(key("A"), best("A7*4 D7*2 A7*2 E7 D7 A7*2"))
        assertEquals(key("E"), best("E5*4 A5*2 B5 E5"))
        assertEquals(key("B"), best("H E F# G#m H"))
    }

    @Test
    fun spelledOutChordsTellTheKey() = assertEquals(best("G D Em C"), best("Gmajor Dmajor Eminor Cmajor"))

    @Test
    fun aMinorKeyIsToldFromItsRelativeMajor() {
        assertEquals(key("Am"), best("Am G F G Am"))
        // the major fifth chord isn't in C
        assertEquals(key("Am"), best("Am E7 G D F C Dm E7"))
        assertEquals(key("C"), best("C Am F G C Am F G C"))
    }

    @Test
    fun anAmbiguousSongHasOtherKeys() {
        val keys = assertNotNull(ChordKeys.of(song("Em C G D Em C G D")))
        assertEquals(setOf(key("Em"), key("G")), (keys.others + keys.best).toSet())
        assertEquals(emptyList(), assertNotNull(ChordKeys.of(song("C F G C Am F G C"))).others)
    }

    @Test
    fun theShapesAndTheSoundingKeyFollowTheCapoAndTransposition() {
        val asWritten = calculator("G D Em C G", key = "G")
        assertEquals(key("G"), asWritten.shapes)
        assertEquals(key("G"), asWritten.sounding(0))
        assertEquals(key("A"), asWritten.sounding(2))
        val transposed = calculator("Bb F Gm Eb Bb", key = "Bb", transpose = -3)
        assertEquals(key("G"), transposed.shapes)
        assertEquals(listOf("G", "D", "Em", "C"), transposed.chords)
        assertEquals(key("G"), transposed.chordsKeys.first())
        assertEquals(3, transposed.capoForOriginalKey)
        assertEquals(key("Bb"), transposed.sounding(3))
    }

    @Test
    fun aKeyWithACapoCanBeTheOneHeardOrTheShapes() {
        for (written in listOf("A", "G")) {
            val keys = calculator("G D Em C G", key = written, capo = 2)
            assertFalse(keys.isWrittenKeyWrong, written)
            assertEquals(key("G"), keys.shapes, written)
            assertEquals(key("A"), keys.sounding(2), written)
        }
    }

    @Test
    fun aRelativeKeyIsNotWrongAndIsKept() {
        val keys = calculator("Em C G D Em", key = "G")
        assertFalse(keys.isWrittenKeyWrong)
        assertEquals(key("G"), keys.shapes)
    }

    @Test
    fun aKeyTheChordsAreNotInIsWrong() {
        // chords as in tabs of Tears in Heaven, Free Fallin' and Shallow that give the recording's key
        for ((chords, written, found) in listOf(
            Triple("C*31 G*37 Am*18 Dm*17 A7*9 E7*4 E*3 C", "A", "C"),
            Triple("F*88 Fsus4*84 Csus4*42 Bb*4 C*2", "A", "F"),
            Triple("Gm*11 F*16 Eb*3 Ebmaj7*10 Cm*7 D*5 Bb*27", "Eb", "Bb"),
        )) {
            val keys = calculator(chords, key = written)
            assertTrue(keys.isWrittenKeyWrong, written)
            assertEquals(key(found), keys.writtenChordsKey)
            assertEquals(key(found), keys.shapes)
        }
        assertTrue(calculator("Am E7 G D F C Dm E7", key = "A", capo = 2).isWrittenKeyWrong)
    }

    @Test
    fun aKeyThatCouldBeRightIsNotWrong() {
        // every chord belongs to E minor too
        assertFalse(calculator("Cadd9*50 Em7*49 Cmaj7*47 C G D", key = "Em").isWrittenKeyWrong)
        // the major fourth chord isn't in E minor, but songs in it use it
        assertFalse(calculator("Em*30 G*10 D*9 A*30 Dm F C", key = "Fm", capo = 1).isWrittenKeyWrong)
        assertFalse(calculator("C*51 G*50 D*49 F*10 A*3 Bb*2", key = "D").isWrittenKeyWrong)
        // two chords fit too many keys
        val few = calculator("G C G C", key = "A")
        assertTrue(few.isGuess)
        assertFalse(few.isWrittenKeyWrong)
    }

    @Test
    fun aTabWithoutAKeyUsesItsChords() {
        val keys = calculator("D A Bm G D", capo = 2)
        assertNull(keys.written)
        assertFalse(keys.isWrittenKeyWrong)
        assertEquals(key("E"), keys.sounding(2))
    }

    @Test
    fun aTabWithoutChordsUsesItsKey() {
        val keys = assertNotNull(KeyCalculator.of("{ch:N.C.}la la", "A", capo = 2, transpose = 0, useFlats = true))
        assertEquals(emptyList(), keys.chords)
        assertEquals(emptyList(), keys.chordsKeys)
        assertEquals(key("G"), keys.shapes)
        assertEquals(key("A"), keys.sounding(2))
    }

    @Test
    fun aTabWithNeitherHasNoCalculator() = assertNull(KeyCalculator.of("la la", "", capo = 0, transpose = 0, useFlats = true))
}
