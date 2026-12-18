package com.gbros.tabslite.data.chord

import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlin.test.Test

/** Tests of [ChordTuning] */
class ChordTuningTest {
    /** How many strings each stringed instrument has */
    private val stringCounts = mapOf(
        Instrument.Guitar to 6,
        Instrument.SevenStringGuitar to 7,
        Instrument.Bass to 4,
        Instrument.Ukulele to 4,
        Instrument.Banjo to 5,
        Instrument.TenorBanjo to 4,
    )

    @Test
    fun everyStringedInstrumentStartsWithItsFreeStandardTuning() {
        assertEquals("E A D G B E", ChordTuning.standard(Instrument.Guitar)?.notes)
        assertEquals("E A D G", ChordTuning.standard(Instrument.Bass)?.notes)
        assertEquals("G C E A", ChordTuning.standard(Instrument.Ukulele)?.notes)
        assertEquals("G D G B D", ChordTuning.standard(Instrument.Banjo)?.notes)
        assertEquals("C G D A", ChordTuning.standard(Instrument.TenorBanjo)?.notes)
        assertNull(ChordTuning.standard(Instrument.Piano))

        for (instrument in stringCounts.keys) {
            val tunings = ChordTuning.forInstrument(instrument)
            assertFalse(tunings.first().isPlus)
            assertTrue(tunings.drop(1).all { it.isPlus }, "$instrument's other tunings need Pro")
        }
    }

    @Test
    fun everyTuningHasOneNotePerString() {
        for ((instrument, strings) in stringCounts) {
            for (tuning in ChordTuning.forInstrument(instrument)) {
                assertEquals(strings, tuning.stringNames.size, tuning.notes)
                assertEquals(instrument, tuning.instrument)
            }
            val notes = ChordTuning.forInstrument(instrument).map { it.notes }
            assertEquals(notes.distinct(), notes, "$instrument has a tuning listed twice")
        }
    }

    @Test
    fun stringNamesStartWithStringOne() {
        assertEquals(listOf("D", "B", "G", "D", "G"), ChordTuning.standard(Instrument.Banjo)?.stringNames)
    }

    @Test
    fun theHighestStringIsLowercaseWhenItsNoteRepeats() {
        assertEquals(listOf("e", "B", "G", "D", "A", "E"), ChordTuning.standard(Instrument.Guitar)?.stringLabels)
        assertEquals(listOf("e", "B", "G", "D", "A", "E", "B"), ChordTuning.standard(Instrument.SevenStringGuitar)?.stringLabels)
        assertEquals(listOf("D", "B", "G", "D", "g"), ChordTuning.standard(Instrument.Banjo)?.stringLabels)
        assertEquals(listOf("A", "D", "G", "C"), ChordTuning.standard(Instrument.TenorBanjo)?.stringLabels)
        assertEquals(listOf("G", "D", "A", "E"), ChordTuning.standard(Instrument.Bass)?.stringLabels)
        assertEquals(listOf("A", "E", "C", "G"), ChordTuning.standard(Instrument.Ukulele)?.stringLabels)
        assertEquals(listOf("d", "A", "G", "D", "A", "D"), ChordTuning.find(Instrument.Guitar, "D A D G A D")?.stringLabels)
        assertEquals(listOf("e", "B", "G", "D", "A", "E", "C"), ChordTuning.find(Instrument.SevenStringGuitar, "C E A D G B E")?.stringLabels)
        assertEquals(listOf("d", "B", "G", "D", "B", "G", "D"), ChordTuning.find(Instrument.SevenStringGuitar, "D G B D G B D")?.stringLabels)
    }

    @Test
    fun proInstrumentsAndTuningsNeedPro() {
        val tenor = ChordTuning.standard(Instrument.TenorBanjo)!!
        assertFalse(tenor.isAvailable(isPlus = false))
        assertTrue(tenor.isAvailable(isPlus = true))

        val dadgad = ChordTuning.find(Instrument.Guitar, "D A D G A D")!!
        assertFalse(dadgad.isAvailable(isPlus = false))
        assertTrue(dadgad.isAvailable(isPlus = true))

        assertTrue(ChordTuning.standard(Instrument.Banjo)!!.isAvailable(isPlus = false))
        assertTrue(ChordTuning.standard(Instrument.Bass)!!.isAvailable(isPlus = false))
        assertFalse(ChordTuning.find(Instrument.Bass, "D A D G")!!.isAvailable(isPlus = false))
    }

    @Test
    fun anUnknownTuningFindsTheStandardOne() {
        assertEquals("G C E A", ChordTuning.find(Instrument.Ukulele, "A D F# B")?.notes)
        assertEquals("G C E A", ChordTuning.find(Instrument.Ukulele, null)?.notes)
    }
}
