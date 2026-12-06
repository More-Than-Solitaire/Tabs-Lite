package com.gbros.tabslite.audio

import com.gbros.tabslite.data.tuner.Note
import com.gbros.tabslite.data.tuner.TunerMode
import com.gbros.tabslite.data.tuner.TuningPresets
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.pow

class PitchTrackerTest {
    private val guitar = TuningPresets.GUITAR_STANDARD.strings

    private fun result(hz: Double) = PitchDetector.Result(hz = hz, clarity = 0.97, rms = 0.1)

    private fun hzAt(midi: Int, cents: Double) = Note.frequency(midi) * 2.0.pow(cents / 1200)

    @Test
    fun autoModePicksNearestString() {
        val tracker = PitchTracker().apply { strings = guitar; mode = TunerMode.Auto }
        val reading = tracker.process(result(hzAt(45, -30.0)), 0)
        assertNotNull(reading)
        assertEquals(1, reading!!.stringIndex)
        assertEquals(45, reading.targetMidi)
        assertEquals(-30.0, reading.cents, 0.5)
    }

    @Test
    fun autoModeFindsEveryStringOfEveryPreset() {
        for (tuning in TuningPresets.all) {
            val distinct = tuning.strings.distinct()
            for (midi in distinct) {
                val tracker = PitchTracker().apply { strings = tuning.strings; mode = TunerMode.Auto }
                val reading = tracker.process(result(Note.frequency(midi)), 0)
                assertEquals("${tuning.id} string $midi", midi, reading!!.targetMidi)
                assertEquals(midi, tuning.strings[reading.stringIndex!!])
            }
        }
    }

    @Test
    fun manualModeUsesSelectedString() {
        val tracker = PitchTracker().apply { strings = guitar; mode = TunerMode.Manual; selectedString = 0 }
        // A2 played while E2 is selected: 5 semitones sharp of the selected string
        val reading = tracker.process(result(Note.frequency(45)), 0)
        assertEquals(40, reading!!.targetMidi)
        assertEquals(500.0, reading.cents, 0.5)
    }

    @Test
    fun chromaticModeUsesNearestNote() {
        val tracker = PitchTracker().apply { strings = guitar; mode = TunerMode.Chromatic }
        val reading = tracker.process(result(hzAt(61, 20.0)), 0)
        assertEquals(61, reading!!.targetMidi)
        assertNull(reading.stringIndex)
    }

    @Test
    fun calibrationShiftsTargets() {
        val tracker = PitchTracker().apply { mode = TunerMode.Chromatic; a4Hz = 432.0 }
        val reading = tracker.process(result(432.0), 0)
        assertEquals(69, reading!!.targetMidi)
        assertEquals(0.0, reading.cents, 0.01)
    }

    @Test
    fun singleOctaveJumpIsIgnored() {
        val tracker = PitchTracker().apply { strings = guitar; mode = TunerMode.Chromatic }
        var t = 0L
        repeat(4) { tracker.process(result(Note.frequency(45)), t); t += 40 }
        val reading = tracker.process(result(Note.frequency(57)), t) // one frame an octave up
        assertEquals(45, reading!!.targetMidi)
    }

    @Test
    fun inTuneAfterHolding() {
        val tracker = PitchTracker().apply { strings = guitar; mode = TunerMode.Auto }
        var t = 0L
        var reading: TunerReading? = null
        while (t < 500) {
            reading = tracker.process(result(hzAt(50, 1.0)), t); t += 40
        }
        assertFalse(reading!!.inTune)
        while (t < 800) {
            reading = tracker.process(result(hzAt(50, 1.0)), t); t += 40
        }
        assertTrue(reading!!.inTune)
    }

    @Test
    fun holdsBrieflyThenClears() {
        val tracker = PitchTracker().apply { strings = guitar; mode = TunerMode.Auto }
        tracker.process(result(Note.frequency(40)), 0)
        assertNotNull(tracker.process(null, 200))
        assertNull(tracker.process(null, 1000))
    }

    @Test
    fun unclearFramesAreIgnored() {
        val tracker = PitchTracker()
        assertNull(tracker.process(PitchDetector.Result(hz = 110.0, clarity = 0.5, rms = 0.1), 0))
    }
}
