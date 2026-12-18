package com.gbros.tabslite.data.tuner

import com.gbros.tabslite.data.chord.ChordNotation
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertTrue
import kotlin.test.Test

/** Tests of [Note] */
class NoteTest {
    @Test
    fun frequencies() {
        assertEquals(440.0, Note.frequency(69), 1e-9)
        assertEquals(82.4069, Note.frequency(40), 1e-3) // E2
        assertEquals(261.6256, Note.frequency(60), 1e-3) // C4
        assertEquals(432.0, Note.frequency(69, a4Hz = 432.0), 1e-9)
    }

    @Test
    fun midiRoundTrips() {
        for (midi in 20..100) {
            assertEquals(midi, Note.nearestMidi(Note.frequency(midi)))
            assertEquals(midi.toDouble(), Note.midiFromFrequency(Note.frequency(midi)), 1e-9)
        }
    }

    @Test
    fun cents() {
        assertEquals(0.0, Note.cents(440.0, 69), 1e-9)
        assertEquals(100.0, Note.cents(Note.frequency(70), 69), 1e-9)
        assertEquals(-50.0, Note.cents(Note.frequency(68.5), 69), 1e-9)
    }

    @Test
    fun names() {
        assertEquals("E2", Note.nameWithOctave(40, useFlats = false))
        assertEquals("C4", Note.nameWithOctave(60, useFlats = false))
        assertEquals("B3", Note.nameWithOctave(59, useFlats = false))
        assertEquals("C#4", Note.nameWithOctave(61, useFlats = false))
        assertEquals("Db4", Note.nameWithOctave(61, useFlats = true))
        assertEquals("B0", Note.nameWithOctave(23, useFlats = false))
        assertEquals("H3", Note.nameWithOctave(59, useFlats = false, notation = ChordNotation.German))
        assertEquals("Mi4", Note.nameWithOctave(64, useFlats = false, notation = ChordNotation.Solfege))
    }

    @Test
    fun presetsAreWellFormed() {
        assertEquals(TuningPresets.all.size, TuningPresets.all.map { it.id }.distinct().size)
        for (instrument in TunerInstrument.entries) {
            val tunings = TuningPresets.forInstrument(instrument)
            assertTrue(tunings.isNotEmpty(), "$instrument has no tunings")
            assertEquals(1, tunings.map { it.strings.size }.distinct().size, "$instrument tunings have different string counts")
            if (!instrument.isPlus) assertFalse(tunings.first().isPlus, "$instrument's first tuning should be free")
        }
    }

    @Test
    fun freeFallback() {
        val dadgad = TuningPresets.byId("guitar_dadgad")!!
        assertEquals(TuningPresets.GUITAR_STANDARD, TuningPresets.freeFallback(dadgad))
        val lowG = TuningPresets.byId("ukulele_low_g")!!
        assertEquals("ukulele_standard", TuningPresets.freeFallback(lowG).id)
        val cello = TuningPresets.byId("cello_standard")!!
        assertEquals(TuningPresets.GUITAR_STANDARD, TuningPresets.freeFallback(cello))
        assertFalse(cello.isAvailable(isPlus = false))
        assertTrue(TuningPresets.byId("guitar_drop_d")!!.isAvailable(isPlus = false))
    }

    @Test
    fun customTuningRoundTrips() {
        val stored = StoredCustomTuning("custom_1", TunerInstrument.Guitar.name, "Open C", listOf(36, 43, 48, 55, 60, 64))
        val tuning = stored.toTuning()
        assertNotNull(tuning)
        assertTrue(tuning!!.isCustom)
        assertTrue(tuning.isPlus)
        assertEquals(stored, tuning.toStored())
    }
}
