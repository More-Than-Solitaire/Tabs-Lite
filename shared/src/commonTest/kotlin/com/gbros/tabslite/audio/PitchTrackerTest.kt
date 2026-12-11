package com.gbros.tabslite.audio

import com.gbros.tabslite.data.tuner.Note
import com.gbros.tabslite.data.tuner.TunerMode
import com.gbros.tabslite.data.tuner.TuningPresets
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlin.test.Test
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
                assertEquals(midi, reading!!.targetMidi, "${tuning.id} string $midi")
                assertEquals(midi, tuning.strings[reading.stringIndex!!])
            }
        }
    }

    /**
     * Play [midi] at [cents] off for [durationMs] from [startMs], one frame every 40 ms
     *
     * @return The readings, in order
     */
    private fun PitchTracker.play(midi: Int, startMs: Long, durationMs: Long = 1000, cents: Double = 0.0): List<TunerReading> =
        (startMs until startMs + durationMs step 40).mapNotNull { process(result(hzAt(midi, cents)), it) }

    /**
     * Pluck each string of [tuning] in turn in Auto mode, letting it ring in tune and then fall
     * silent, as the tuner screen sees it
     *
     * @return The strings the screen marks tuned (those with an in-tune reading)
     */
    private fun tuneEveryStringInAutoMode(tuning: List<Int>): Set<Int> {
        val tracker = PitchTracker().apply { strings = tuning; mode = TunerMode.Auto }
        val tunedOnScreen = mutableSetOf<Int>()
        var t = 0L
        for (midi in tuning) {
            val readings = tracker.play(midi, t)
            readings.filter { it.inTune }.forEach { tunedOnScreen += it.stringIndex!! }
            t += 1000
            // silence long enough for the tracker to let go of the note
            assertNull(tracker.process(null, t + PitchTracker.DEFAULT_HOLD_MS + 100))
            t += 1000
        }
        assertEquals(tuning.indices.toSet(), tracker.tunedStrings, "tracker's tuned strings")
        return tunedOnScreen
    }

    @Test
    fun autoModeTunesEveryStringOfTwelveStringStandard() {
        val twelveString = TuningPresets.all.first { it.id == "guitar12_standard" }.strings
        assertEquals(listOf(40, 52, 45, 57, 50, 62, 55, 67, 59, 59, 64, 64), twelveString)
        assertEquals(twelveString.indices.toSet(), tuneEveryStringInAutoMode(twelveString))
    }

    @Test
    fun autoModeTunesEveryStringOfTwelveStringDropD() {
        val dropD = TuningPresets.all.first { it.id == "guitar12_drop_d" }.strings
        // D3 twice: the octave string of the low D course and the D course
        assertEquals(50, dropD[1])
        assertEquals(50, dropD[4])
        assertEquals(dropD.indices.toSet(), tuneEveryStringInAutoMode(dropD))
    }

    @Test
    fun autoModeTunesEveryStringOfCustomTuningWithRepeatedNotes() {
        val custom = listOf(50, 57, 50, 57, 62, 62)
        assertEquals(custom.indices.toSet(), tuneEveryStringInAutoMode(custom))
    }

    @Test
    fun octaveCoursesAreDifferentStrings() {
        val twelveString = TuningPresets.all.first { it.id == "guitar12_standard" }.strings
        for ((low, high) in listOf(0 to 1, 2 to 3, 4 to 5, 6 to 7)) {
            assertEquals(12, twelveString[high] - twelveString[low])
            val tracker = PitchTracker().apply { strings = twelveString; mode = TunerMode.Auto }
            assertEquals(low, tracker.play(twelveString[low], 0).last().stringIndex)
            val trackerHigh = PitchTracker().apply { strings = twelveString; mode = TunerMode.Auto }
            assertEquals(high, trackerHigh.play(twelveString[high], 0).last().stringIndex)
        }
    }

    @Test
    fun secondStringOfUnisonPairIsPickedUpOnceFirstIsTuned() {
        val twelveString = TuningPresets.all.first { it.id == "guitar12_standard" }.strings
        val tracker = PitchTracker().apply { strings = twelveString; mode = TunerMode.Auto }
        // the first B3 string, in tune
        val first = tracker.play(59, 0, durationMs = 640)
        assertEquals(8, first.first().stringIndex)
        assertTrue(first.last().inTune)
        assertEquals(setOf(8), tracker.tunedStrings)
        // the other B3 string, 30 cents flat, plucked while the first still rings
        val second = tracker.play(59, 1000, cents = -30.0)
        assertTrue(second.all { it.stringIndex == 9 })
        assertTrue(second.none { it.inTune })
        assertEquals(setOf(8), tracker.tunedStrings)
        // tuned up to pitch
        assertTrue(tracker.play(59, 2000, durationMs = 1500).last().let { it.inTune && it.stringIndex == 9 })
        assertEquals(setOf(8, 9), tracker.tunedStrings)
    }

    @Test
    fun unisonPairDoesNotFlickerOnceBothAreTuned() {
        val twelveString = TuningPresets.all.first { it.id == "guitar12_standard" }.strings
        val tracker = PitchTracker().apply { strings = twelveString; mode = TunerMode.Auto }
        tracker.play(64, 0, durationMs = 2000)
        assertEquals(setOf(10, 11), tracker.tunedStrings)
        val readings = tracker.play(64, 2000)
        assertEquals(1, readings.map { it.stringIndex }.distinct().size)
        assertTrue(readings.last().inTune)
    }

    @Test
    fun tunedStringsClearWhenTheTuningChanges() {
        val tracker = PitchTracker().apply { strings = guitar; mode = TunerMode.Auto }
        tracker.play(40, 0)
        assertEquals(setOf(0), tracker.tunedStrings)
        tracker.mode = TunerMode.Manual
        assertEquals(setOf(0), tracker.tunedStrings)
        tracker.strings = TuningPresets.all.first { it.id == "guitar_drop_d" }.strings
        assertEquals(emptySet(), tracker.tunedStrings)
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
