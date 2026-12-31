package com.gbros.tabslite.audio

import com.gbros.tabslite.data.chord.ChordSequence
import com.gbros.tabslite.data.tab.TabContent
import kotlin.math.sqrt
import kotlin.random.Random
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** Tests of [ChordFollowCalibrator] and [ChordCalibrationRecording] */
class ChordFollowCalibratorTest {
    /** Milliseconds between frames, as at 48 kHz with a hop of 2048 */
    private val frameMs = 43L
    /** Seeded, so the noise is the same every run */
    private val random = Random(11)

    /** Eight chords, played in order while calibrating */
    private val sequence = ChordSequence.from(
        TabContent("[Verse]\n{ch:C} {ch:G} {ch:Am} {ch:F} {ch:C} {ch:G} {ch:F} {ch:C}").contentBlocks
    )

    /**
     * What a phone hears for the chord at [index] of [song] with [offset] semitones of capo: each note, [fifth] of the fifth
     * above it, a little noise, at [flatness]
     */
    private fun heard(index: Int, flatness: Double, fifth: Double = 0.25, offset: Int = 0, song: ChordSequence = sequence): ChromaFrame {
        val chroma = DoubleArray(12) { random.nextDouble(0.0, 0.2) }
        for (note in song.events[index].pitchClasses) {
            val pc = (note + offset) % 12
            chroma[pc] += 1.0
            chroma[(pc + 7) % 12] += fifth
        }
        val length = sqrt(chroma.sumOf { it * it })
        return ChromaFrame(DoubleArray(12) { chroma[it] / length }, rms = 0.05, flux = 0.0, flatness = flatness)
    }

    /**
     * Records the player playing each chord of [song] for [secondsEach], tapping Next about 200 ms after each change, as
     * a phone at [flatness] hears it
     */
    private fun record(
        secondsEach: Double,
        flatness: Double,
        fifth: Double = 0.25,
        offset: Int = 0,
        song: ChordSequence = sequence,
        chords: Int = song.events.size,
    ): ChordCalibrationRecording {
        val recording = ChordCalibrationRecording(song, 0)
        val framesEach = (secondsEach * 1000 / frameMs).toInt()
        val tapAfter = 200 / frameMs
        var timeMs = 0L
        for (index in 0 until chords) {
            for (f in 0 until framesEach) {
                if (index > 0 && f.toLong() == tapAfter) recording.next()
                recording.add(heard(index, flatness, fifth, offset, song), timeMs)
                timeMs += frameMs
            }
        }
        return recording
    }

    @Test
    fun loosensTheNoiseLimitForAPhoneThatHearsNotesAsNoisy() {
        val recording = record(secondsEach = 3.0, flatness = 0.55)
        assertTrue(recording.canFinish)
        val result = assertNotNull(ChordFollowCalibrator.fit(recording, capo = 0, current = ChordFollowCalibration.DEFAULT))
        assertTrue(result.calibration.maxFlatness > 0.55, "max flatness ${result.calibration.maxFlatness}")
        assertTrue(result.accuracyBefore < 0.2, "before ${result.accuracyBefore}")
        assertTrue(result.accuracyAfter > 0.7, "after ${result.accuracyAfter}")
        assertTrue(result.improved)
        assertTrue(result.report.applied)
        assertEquals(7, result.report.chordChanges)
    }

    @Test
    fun keepsTheDefaultsWhereTheyAlreadyWork() {
        val result = assertNotNull(ChordFollowCalibrator.fit(record(3.0, flatness = 0.05), 0, ChordFollowCalibration.DEFAULT))
        assertEquals(ChordFollowCalibration.DEFAULT.maxFlatness, result.calibration.maxFlatness)
        assertTrue(result.accuracyAfter >= result.accuracyDefault)
        // following was already good, so a fit can't be clearly better
        assertEquals(false, result.improved, "before ${result.accuracyBefore}, after ${result.accuracyAfter}")
    }

    @Test
    fun replaysAPlayerMovingBackForARepeat() {
        val recording = record(secondsEach = 3.0, flatness = 0.05)
        // the player goes back to the fifth chord and plays to the end again
        var timeMs = recording.lastTimeMs!! + frameMs
        recording.setPosition(4)
        for (index in 4 until sequence.events.size) {
            for (f in 0 until (3000 / frameMs).toInt()) {
                if (index > 4 && f == 5) recording.next()
                recording.add(heard(index, flatness = 0.05), timeMs)
                timeMs += frameMs
            }
        }
        val result = assertNotNull(ChordFollowCalibrator.fit(recording, 0, ChordFollowCalibration.DEFAULT))
        assertTrue(result.accuracyDefault > 0.7, "default replay ${result.accuracyDefault}")
        assertTrue(result.report.fittedReplay.missedChanges < 0.3, "missed ${result.report.fittedReplay.missedChanges}")
    }

    @Test
    fun findsTheCapo() {
        val result = assertNotNull(ChordFollowCalibrator.fit(record(3.0, flatness = 0.05, offset = 3), capo = 3, current = ChordFollowCalibration.DEFAULT))
        assertEquals(3, result.keyOffset)
    }

    @Test
    fun expectsNoCapoWhereTheCapoFitsAsWell() {
        // three frets up, a diminished seventh has the same four notes, so both keys tell these chords apart as well
        val diminished = ChordSequence.from(TabContent("{ch:Cdim7} {ch:C#dim7} {ch:Ddim7} {ch:Cdim7} {ch:C#dim7} {ch:Ddim7}").contentBlocks)
        val recording = ChordCalibrationRecording(diminished, 0)
        for ((index, chord) in diminished.events.withIndex()) {
            if (index > 0) recording.next()
            repeat(70) { f ->
                val chroma = DoubleArray(12) { if (it in chord.pitchClasses) 0.5 else 0.0 }
                recording.add(ChromaFrame(chroma, rms = 0.05, flux = 0.0, flatness = 0.05), (index * 70 + f) * frameMs)
            }
        }
        // most players play the chords as written, without the capo the tab asks for
        assertEquals(0, assertNotNull(ChordFollowCalibrator.fit(recording, capo = 3, current = ChordFollowCalibration.DEFAULT)).keyOffset)
    }

    @Test
    fun weighsOvertonesAsThisInstrumentSoundsThem() {
        val result = assertNotNull(ChordFollowCalibrator.fit(record(3.0, flatness = 0.05, fifth = 0.6), 0, ChordFollowCalibration.DEFAULT))
        assertTrue(result.calibration.fifthAboveWeight >= 0.4, "fifth weight ${result.calibration.fifthAboveWeight}")
    }

    @Test
    fun reportsWhatWasHeardForEachChord() {
        val report = assertNotNull(ChordFollowCalibrator.fit(record(3.0, flatness = 0.05), 0, ChordFollowCalibration.DEFAULT)).report
        assertEquals(setOf("C", "G", "Am", "F"), report.chords.map { it.name }.toSet())
        assertTrue(report.chords.all { it.chroma.size == 12 })
        assertEquals(3, report.flatnessPercentiles.size)
        assertEquals(ChordFollowCalibration.DEFAULTS_VERSION, report.defaultsVersion)
    }

    @Test
    fun aChordWrittenTwoWaysStillShowsTheKey() {
        // C#m and Dbm are the same chord, played here with a capo on the 3rd fret
        val song = ChordSequence.from(TabContent("{ch:C#m} {ch:E} {ch:Dbm} {ch:E} {ch:C#m} {ch:E} {ch:Dbm} {ch:E}").contentBlocks)
        val result = assertNotNull(ChordFollowCalibrator.fit(record(3.0, flatness = 0.05, offset = 3, song = song), capo = 3, current = ChordFollowCalibration.DEFAULT))
        assertEquals(3, result.keyOffset)
    }

    @Test
    fun aChordHeardAsAnotherNameForItsNotesIsRight() {
        for (tab in listOf("{ch:C#m} {ch:A} {ch:Dbm} {ch:E}", "{ch:C7sus} {ch:F} {ch:C7sus4} {ch:Gm}", "{ch:D} {ch:G} {ch:D/F#} {ch:A}")) {
            val song = ChordSequence.from(TabContent("$tab $tab").contentBlocks)
            val report = assertNotNull(ChordFollowCalibrator.fit(record(3.0, flatness = 0.05, song = song), 0, ChordFollowCalibration.DEFAULT)).report
            // each name is still reported by itself, with only its own frames
            assertEquals(song.distinctChords.map { it.name }.toSet(), report.chords.map { it.name }.toSet())
            assertEquals(report.frames, report.chords.sumOf { it.frames })
            assertEquals(4, report.distinctChords)
            for (chord in report.chords) {
                assertTrue(chord.defaultAccuracy > 0.9, "${chord.name} with the defaults: ${chord.defaultAccuracy}")
                assertTrue(chord.fittedAccuracy > 0.9, "${chord.name} fitted: ${chord.fittedAccuracy}")
            }
        }
    }

    @Test
    fun cannotFitToOneChordWrittenTwoWays() {
        for (tab in listOf("{ch:C#m} {ch:Dbm}", "{ch:D} {ch:D/F#}")) {
            val song = ChordSequence.from(TabContent("$tab $tab $tab $tab").contentBlocks)
            assertNull(ChordFollowCalibrator.fit(record(3.0, flatness = 0.05, song = song), 0, ChordFollowCalibration.DEFAULT))
        }
    }

    @Test
    fun needsEnoughChordChanges() {
        val recording = record(secondsEach = 8.0, flatness = 0.05, chords = 4)
        assertEquals(3, recording.chordChanges)
        assertEquals(false, recording.canFinish)
    }

    @Test
    fun cannotFitToSilence() {
        val recording = ChordCalibrationRecording(sequence, 0)
        repeat(1000) { recording.add(ChromaFrame(DoubleArray(12), rms = 0.0, flux = 0.0, flatness = 1.0), it * frameMs) }
        repeat(7) { recording.next() }
        assertNull(ChordFollowCalibrator.fit(recording, 0, ChordFollowCalibration.DEFAULT))
    }

    @Test
    fun aMoveBeforeAnyAudioReplacesTheStart() {
        val recording = ChordCalibrationRecording(sequence, 0)
        recording.setPosition(4)
        assertEquals(4, recording.eventIndex)
        recording.next()
        assertEquals(5, recording.eventIndex)
        assertEquals(1, recording.chordChanges)
    }

    @Test
    fun aMoveBeforeAnyAudioKeepsTheFirstChordsFrames() {
        val moved = ChordCalibrationRecording(sequence, 0)
        val started = ChordCalibrationRecording(sequence, 1)
        moved.setPosition(1)
        for (recording in listOf(moved, started)) {
            var timeMs = 0L
            for (index in 1 until sequence.events.size) {
                if (index > 1) recording.next()
                repeat(70) {
                    recording.add(heard(index, flatness = 0.05), timeMs)
                    timeMs += frameMs
                }
            }
        }
        val frames = listOf(moved, started).map { assertNotNull(ChordFollowCalibrator.fit(it, 0, ChordFollowCalibration.DEFAULT)).report.frames }
        assertEquals(frames[1], frames[0])
    }

    @Test
    fun reportsWhyTheDefaultsFailedAndHowTheFitFollowed() {
        val result = assertNotNull(
            ChordFollowCalibrator.fit(record(3.0, flatness = 0.55), 0, ChordFollowCalibration.DEFAULT, sampleRate = 48_000, instrument = "Guitar")
        )
        val report = result.report
        // the defaults threw nearly every frame away as noise, so never found the key or reached a chord change
        assertTrue(report.defaultReplay.droppedNoise > 0.9, "default noise ${report.defaultReplay.droppedNoise}")
        assertNull(report.defaultReplay.keyFoundSeconds)
        assertTrue(report.defaultReplay.missedChanges > 0.9, "default missed ${report.defaultReplay.missedChanges}")
        // the fit used them, found the key quickly and landed on most changes within a second or so
        assertTrue(report.fittedReplay.droppedNoise < 0.1, "fitted noise ${report.fittedReplay.droppedNoise}")
        assertTrue(assertNotNull(report.fittedReplay.keyFoundSeconds) < 10.0)
        assertTrue(report.fittedReplay.missedChanges < 0.3, "fitted missed ${report.fittedReplay.missedChanges}")
        assertTrue(report.fittedReplay.landingSecondsPercentiles[0] < 1.5, "landing ${report.fittedReplay.landingSecondsPercentiles}")
        assertEquals(result.accuracyAfter, report.fittedReplay.accuracy)
        assertEquals(result.accuracyDefault, report.defaultReplay.accuracy)
    }

    @Test
    fun tracesWhereThePlayerWasAndWhereFollowingWas() {
        val report = assertNotNull(ChordFollowCalibrator.fit(record(3.0, flatness = 0.05), 0, ChordFollowCalibration.DEFAULT)).report
        // 8 chords of 3 seconds, every half second
        assertTrue(report.tappedPositions.size in 46..49, "${report.tappedPositions.size} steps")
        assertEquals(0, report.tappedPositions.first())
        assertEquals(7, report.tappedPositions.last())
        assertEquals(report.tappedPositions.size, report.fittedReplay.positions.size)
        val agreeing = report.tappedPositions.zip(report.fittedReplay.positions).count { (tapped, followed) -> tapped == followed }
        assertTrue(agreeing > report.tappedPositions.size / 2, "$agreeing steps agree")
        assertEquals(3.0, report.chordSecondsPercentiles[1], 0.1)
    }

    @Test
    fun reportsTheSetup() {
        val report = assertNotNull(
            ChordFollowCalibrator.fit(record(3.0, flatness = 0.05), 0, ChordFollowCalibration.DEFAULT, sampleRate = 44_100, instrument = "Ukulele")
        ).report
        assertEquals(8, report.tabChords)
        assertEquals(4, report.distinctChords)
        assertEquals(44_100, report.sampleRate)
        assertEquals("Ukulele", report.instrument)
        assertEquals(ChromaExtractor.OCTAVE_BANDS, report.pitchRange.octaveEnergy.size)
        assertEquals(3, report.pitchRange.lowestHzPercentiles.size)
    }

    @Test
    fun nextSkipsAChordWrittenSeveralTimesInARow() {
        val repeats = ChordSequence.from(TabContent("{ch:G} {ch:G} {ch:G} {ch:C} {ch:C} {ch:D}").contentBlocks)
        val recording = ChordCalibrationRecording(repeats, 0)
        recording.next()
        assertEquals(3, recording.eventIndex)
        recording.next()
        assertEquals(5, recording.eventIndex)
        assertNull(recording.nextDifferentChord(5))
        recording.next()
        assertEquals(5, recording.eventIndex)
        assertEquals(2, recording.chordChanges)
    }
}
