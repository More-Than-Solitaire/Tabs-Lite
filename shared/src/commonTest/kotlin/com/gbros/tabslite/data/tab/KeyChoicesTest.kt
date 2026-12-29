package com.gbros.tabslite.data.tab

import com.gbros.tabslite.data.chord.ChordProfile
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** Tests of [KeyChoices] */
class KeyChoicesTest {
    /** The key choices of a tab with these [chords] and the [extra] text after them */
    private fun choices(
        chords: String,
        key: String = "",
        capo: Int = 0,
        transpose: Int = 0,
        useFlats: Boolean = true,
        simplify: ChordProfile? = null,
        extra: String = "",
    ) = KeyChoices.of(chords.split(' ').joinToString(" ") { "{ch:$it}la" } + extra, key, capo, transpose, useFlats, simplify)

    @Test
    fun easierKeysComeWithTheCapoForTheOriginalKey() {
        val easier = choices("Bb F Gm Eb", key = "Bb")!!.easier
        assertEquals(listOf("G", "C", "A"), easier.map { it.key })
        assertEquals(listOf(-3, 2, -1), easier.map { it.transpose })
        assertEquals(listOf(3, 10, 1), easier.map { it.capo })
        assertEquals(listOf("G", "D", "Em", "C"), easier.first().chords)
        assertEquals(listOf(emptyList(), listOf("F"), listOf("F#m")), choices("Bb F Gm Eb", useFlats = false)!!.easier.map { it.harderChords })
    }

    @Test
    fun aTabWithACapoCountsFromIt() {
        val keys = choices("C G Am F", capo = 2)!!
        assertEquals(2, keys.written.capo)
        assertEquals(listOf(-5 to 7), keys.easier.filter { it.harderChords.isEmpty() }.map { it.transpose to it.capo })
        // up to where the capo was is no capo
        assertEquals(0, choices("C G Am F", capo = 2, transpose = 2)!!.current.capo)
        assertEquals(11, choices("C G Am F", capo = 2, transpose = 3)!!.current.capo)
    }

    @Test
    fun nothingIsEasierThanOpenChords() {
        assertEquals(emptyList(), choices("G D Em C")!!.easier)
        assertEquals(emptyList(), choices("G D7 Em7 Cadd9 D/F#")!!.easier)
    }

    @Test
    fun chordsAreRatedAsSimplified() {
        assertEquals(listOf("Gmaj9"), choices("Gmaj9")!!.written.chords)
        val simplified = choices("C#m7b5 Em", simplify = ChordProfile.forLevel(1))!!
        assertEquals(listOf("Dbm", "Em"), simplified.written.chords)
    }

    @Test
    fun theKeyShownIsAChoiceToo() {
        val keys = choices("Bb F Gm Eb", key = "Bb", transpose = 1)!!
        assertEquals("B", keys.current.key)
        assertEquals(11, keys.current.capo)
        assertEquals(listOf(0, 1, -3, 2, -1), keys.all.map { it.transpose })
        assertTrue(keys.isTransposed)
    }

    @Test
    fun choosingAKeyKeepsTheOrder() {
        for (transpose in listOf(0, -3, 2, -1)) {
            assertEquals(listOf(0, -3, 2, -1), choices("Bb F Gm Eb", transpose = transpose)!!.all.map { it.transpose })
        }
    }

    @Test
    fun anOctaveFromAChoiceIsThatChoice() {
        // some TVs say 9 for 3 down
        val keys = choices("Bb F Gm Eb", transpose = 9)!!
        assertEquals(3, keys.current.capo)
        assertEquals(listOf(0, -3, 2, -1), keys.all.map { it.transpose })
        assertFalse(choices("Bb F Gm Eb", transpose = -12)!!.isTransposed)
    }

    @Test
    fun keysThatWouldMoveTablatureUpTheNeckAreLeftOut() {
        val low = choices("Bb F Gm Eb", extra = "\ne|--1--3--|\nB|--------|")!!
        assertEquals(listOf(2, -1), low.easier.map { it.transpose }.filter { it != 4 })
        val high = choices("Bb F Gm Eb", extra = "\ne|--5--3--|\nB|--------|")!!
        assertEquals(-3, high.easier.first().transpose)
    }

    @Test
    fun aGermanHIsCountedAsB() {
        val keys = choices("E A H")!!
        assertEquals(listOf("E", "A", "B"), keys.written.chords)
        assertEquals(listOf("B"), keys.written.harderChords)
    }

    @Test
    fun aTabWithoutChordsHasNoKeys() = assertNull(KeyChoices.of("{ch:N.C.}la la", "C", 0, 0, useFlats = false, simplify = null))
}
