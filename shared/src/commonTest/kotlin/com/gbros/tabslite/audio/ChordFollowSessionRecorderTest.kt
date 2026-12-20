package com.gbros.tabslite.audio

import com.gbros.tabslite.data.chord.ChordSequence
import com.gbros.tabslite.data.tab.TabContent
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** Tests of [ChordFollowSessionRecorder] */
class ChordFollowSessionRecorderTest {
    /** Milliseconds between frames, as at 48 kHz with a hop of 2048 */
    private val frameMs = 50L

    /** Eight chords, four of them different */
    private val sequence = ChordSequence.from(
        TabContent("[Verse]\n{ch:C} {ch:G} {ch:Am} {ch:F} {ch:C} {ch:G} {ch:F} {ch:C}").contentBlocks
    )

    /** A frame of a chord at a normal level, with its lowest note at [lowHz] and highest at [highHz] */
    private fun sound(lowHz: Double = 110.0, highHz: Double = 660.0) = ChromaFrame(
        DoubleArray(12) { if (it == 0) 1.0 else 0.0 },
        rms = 0.05,
        flux = 0.0,
        flatness = 0.1,
        lowestHz = lowHz,
        highestHz = highHz,
        octaveEnergy = DoubleArray(ChromaExtractor.OCTAVE_BANDS) { if (it == 2) 1.0 else 0.0 },
    )

    /** Silence: no chroma and no level */
    private val silence = ChromaFrame(DoubleArray(12), rms = 0.0, flux = 0.0, flatness = 1.0)

    /** A frame quieter than the default calibration's quietest sound but loud enough to be playing; the listener gives it no chroma */
    private val quiet = ChromaFrame(DoubleArray(12), rms = 0.001, flux = 0.0, flatness = 1.0)

    /** A recorder with the defaults, and [seconds] of [frame] added on [state] with [use], from [startMs]; returns the next time */
    private fun ChordFollowSessionRecorder.play(
        seconds: Double,
        state: ChordFollowState,
        use: FrameUse = FrameUse.Used,
        frame: ChromaFrame = sound(),
        startMs: Long = 0,
    ): Long {
        var timeMs = startMs
        repeat((seconds * 1000 / frameMs).toInt()) {
            add(frame, timeMs, state, use)
            timeMs += frameMs
        }
        return timeMs
    }

    /** A new recorder with the default calibration */
    private fun recorder(calibration: ChordFollowCalibration = ChordFollowCalibration.DEFAULT, knownKey: Boolean = false) =
        ChordFollowSessionRecorder(sequence, capo = 2, calibration = calibration, keyFromCalibration = knownKey)

    /** Following at [index] */
    private fun following(index: Int, struggling: Boolean = false) =
        ChordFollowState(index, 0.9, ChordFollowStatus.Following, keyOffset = 2, struggling = struggling)

    /** Still searching for the key at [index] */
    private fun listening(index: Int) = ChordFollowState(index, 1.0, ChordFollowStatus.Listening, keyOffset = null)

    @Test
    fun sendsNothingForUnderHalfAMinuteOfSound() {
        val recorder = recorder()
        val t = recorder.play(20.0, following(0))
        recorder.play(60.0, following(0), FrameUse.Silent, frame = silence, startMs = t)
        assertNull(recorder.report(48_000, "Guitar"))
    }

    @Test
    fun metricsNeedTenSecondsOfSound() {
        val recorder = recorder()
        recorder.play(8.0, following(0))
        assertNull(recorder.metrics())
    }

    @Test
    fun metricsCountKeySwitchesAndTheTimeInEachStatus() {
        val recorder = recorder()
        var t = recorder.play(5.0, listening(0))
        t = recorder.play(10.0, following(1), startMs = t)
        t = recorder.play(5.0, following(1).copy(keyOffset = 5), startMs = t)
        recorder.play(20.0, following(1).copy(status = ChordFollowStatus.Lost, keyOffset = 5), startMs = t)
        val metrics = assertNotNull(recorder.metrics())
        assertEquals(1, metrics.keySwitches)
        assertEquals(5.0, metrics.keyFoundSeconds!!, 0.1)
        assertEquals(12.5, metrics.listeningPercent, 0.5)
        assertEquals(37.5, metrics.followingPercent, 0.5)
        assertEquals(50.0, metrics.lostPercent, 0.5)
    }

    @Test
    fun silenceIsInNoStatusShare() {
        val recorder = recorder()
        var t = recorder.play(10.0, following(0))
        // the player stops to write feedback, still following
        t = recorder.play(40.0, following(0), FrameUse.Silent, frame = silence, startMs = t)
        recorder.play(10.0, following(0).copy(status = ChordFollowStatus.Lost), startMs = t)
        val metrics = assertNotNull(recorder.metrics())
        assertEquals(50.0, metrics.followingPercent, 0.5)
        assertEquals(50.0, metrics.lostPercent, 0.5)
    }

    @Test
    fun measuresTimeWithTheCapoWithoutItAndInAnotherKey() {
        // the tab's capo is on 2
        val recorder = recorder()
        var t = recorder.play(5.0, listening(0))
        t = recorder.play(10.0, following(1).copy(keyOffset = 0), startMs = t)
        t = recorder.play(5.0, following(1), startMs = t)
        recorder.play(5.0, following(1).copy(keyOffset = 7), startMs = t)
        val metrics = assertNotNull(recorder.metrics())
        assertEquals(25.0, metrics.unexpectedKeyPercent!!, 0.5)
        assertEquals(25.0, metrics.capoKeyPercent!!, 0.5)
    }

    @Test
    fun measuresHowOftenABassNoteStandsOut() {
        val recorder = recorder()
        val t = recorder.play(15.0, following(0))
        recorder.play(5.0, following(0), frame = ChromaFrame(DoubleArray(12) { if (it == 0) 1.0 else 0.0 }, rms = 0.05, flux = 0.0, flatness = 0.1), startMs = t)
        assertEquals(75.0, assertNotNull(recorder.metrics()).bassHeardPercent, 0.5)
    }

    @Test
    fun hasNoCapoShareForATabWithoutACapo() {
        val recorder = ChordFollowSessionRecorder(sequence, capo = 0, calibration = ChordFollowCalibration.DEFAULT, keyFromCalibration = false)
        recorder.play(20.0, following(0).copy(keyOffset = 0))
        val metrics = assertNotNull(recorder.metrics())
        assertNull(metrics.capoKeyPercent)
        assertEquals(0.0, metrics.unexpectedKeyPercent)
    }

    @Test
    fun measuresWhichWayThePlayerPutItRight() {
        val recorder = recorder()
        var t = recorder.play(12.0, following(3))
        recorder.correction(1)
        t = recorder.play(2.0, following(1), startMs = t)
        recorder.correction(4)
        t = recorder.play(2.0, following(2), startMs = t)
        recorder.correction(0)
        recorder.play(2.0, following(0), startMs = t)
        assertEquals(66.7, assertNotNull(recorder.metrics()).correctionsBackPercent!!, 0.1)
    }

    @Test
    fun metricsIncludeTheFollowersDiagnostics() {
        val recorder = recorder()
        assertNull(assertNotNull(recorder.play(20.0, following(0)).let { recorder.metrics() }).changesWithoutResetPercent)
        recorder.diagnostics = ChordFollowDiagnostics().apply {
            chordChanges = 10
            changesWithoutReset = 2
            smoothResets = 25
            tempoSamples = 4
            pausedTempoSamples = 1
            switchesCountedAcrossSeek = 1
            heldMoves = 15
            keySwitchesRefused = 3
            tapGraces = 4
            tapGracesTimedOut = 1
            tempoMultipleSamples = 2
            tempoOffGridSamples = 1
        }
        val metrics = assertNotNull(recorder.metrics())
        assertEquals(20.0, metrics.changesWithoutResetPercent)
        assertEquals(2.5, metrics.smoothResetsPerChange)
        assertEquals(25.0, metrics.pausedTempoPercent)
        assertEquals(1, metrics.switchesCountedAcrossSeek)
        assertEquals(1.5, metrics.heldMovesPerChange)
        assertEquals(3, metrics.keySwitchesRefused)
        assertEquals(25.0, metrics.tapGraceTimeoutPercent)
        assertEquals(50.0, metrics.tempoMultiplePercent)
        assertEquals(25.0, metrics.tempoOffGridPercent)
    }

    @Test
    fun reportsWhatFramesWereDroppedAndWhy() {
        val recorder = recorder()
        var t = recorder.play(20.0, following(0), FrameUse.Used)
        t = recorder.play(10.0, following(0), FrameUse.Noise, startMs = t)
        t = recorder.play(5.0, following(0), FrameUse.NoMatch, startMs = t)
        t = recorder.play(5.0, following(0), FrameUse.Silent, frame = quiet, startMs = t)
        // true silence isn't sound, so it's in no share
        recorder.play(30.0, following(0), FrameUse.Silent, frame = silence, startMs = t)
        val report = assertNotNull(recorder.report(48_000, "Guitar"))
        assertEquals(0.25, report.droppedNoise, 0.01)
        assertEquals(0.125, report.droppedNoMatch, 0.01)
        assertEquals(0.125, report.droppedSilent, 0.01)
        assertEquals(40.0, report.soundSeconds, 0.2)
        assertEquals(70.0, report.durationSeconds, 0.2)
    }

    @Test
    fun reportsHowLongFindingTheKeyTookAndTheTimeInEachStatus() {
        val recorder = recorder()
        var t = recorder.play(8.0, listening(0))
        t = recorder.play(20.0, following(1), startMs = t)
        t = recorder.play(5.0, ChordFollowState(1, 0.2, ChordFollowStatus.Lost, keyOffset = 2), startMs = t)
        recorder.play(10.0, following(2, struggling = true), startMs = t)
        val report = assertNotNull(recorder.report(48_000, "Guitar"))
        assertEquals(8.0, assertNotNull(report.keyFoundSeconds), 0.1)
        assertEquals(2, report.keyOffset)
        assertFalse(report.keyFromCalibration)
        assertEquals(8.0, report.listeningSeconds, 0.1)
        assertEquals(30.0, report.followingSeconds, 0.1)
        assertEquals(5.0, report.lostSeconds, 0.1)
        assertTrue(report.struggled)
        assertEquals(10.0, report.strugglingSeconds, 0.1)
        assertEquals(2, report.chordChanges)
    }

    @Test
    fun neverFindingTheKeyReportsNull() {
        val recorder = recorder()
        recorder.play(40.0, listening(0))
        val report = assertNotNull(recorder.report(48_000, "Guitar"))
        assertNull(report.keyFoundSeconds)
        assertNull(report.keyOffset)
        assertFalse(report.struggled)
    }

    @Test
    fun recordsCorrectionsWithWhereFollowingWas() {
        val recorder = recorder()
        val t = recorder.play(12.0, following(3))
        recorder.correction(5)
        recorder.play(30.0, following(5), startMs = t)
        val correction = assertNotNull(recorder.report(48_000, "Guitar")).corrections.single()
        assertEquals(3, correction.from)
        assertEquals(5, correction.to)
        assertEquals(12.0, correction.atSeconds, 0.1)
    }

    @Test
    fun ignoresCorrectionsAtTheStartAndCapsThem() {
        val recorder = recorder()
        recorder.correction(1)
        var t = recorder.play(1.0, following(0))
        recorder.correction(1)
        t = recorder.play(5.0, following(0), startMs = t)
        repeat(ChordFollowSessionRecorder.MAX_CORRECTIONS + 10) { recorder.correction(it % 8) }
        recorder.play(40.0, following(0), startMs = t)
        val report = assertNotNull(recorder.report(48_000, "Guitar"))
        assertEquals(ChordFollowSessionRecorder.MAX_CORRECTIONS, report.corrections.size)
        assertEquals(0, report.corrections.first().to)
    }

    @Test
    fun tracesThePositionEveryHalfSecondUpToTheCap() {
        val recorder = recorder()
        val t = recorder.play(10.0, following(1))
        recorder.play(1000.0, following(2), startMs = t)
        val positions = assertNotNull(recorder.report(48_000, "Guitar")).positions
        assertEquals(ChordFollowCalibrator.MAX_TRACE_STEPS, positions.size)
        assertEquals(List(20) { 1 }, positions.take(20))
        assertEquals(2, positions.last())
    }

    @Test
    fun reportsThePitchRangeOfTheFirstTenMinutes() {
        val recorder = recorder()
        val t = recorder.play(600.0, following(0), frame = sound(lowHz = 80.0, highHz = 400.0))
        // after the trace is full a ukulele's range wouldn't change the report
        recorder.play(600.0, following(0), frame = sound(lowHz = 260.0, highHz = 1000.0), startMs = t)
        val range = assertNotNull(recorder.report(48_000, "Guitar")).pitchRange
        assertEquals(listOf(80.0, 80.0, 80.0), range.lowestHzPercentiles)
        assertEquals(listOf(400.0, 400.0, 400.0), range.highestHzPercentiles)
        assertEquals(1.0, range.octaveEnergy[2])
        assertEquals(ChromaExtractor.OCTAVE_BANDS, range.octaveEnergy.size)
    }

    @Test
    fun reportsTheSetupAndCalibration() {
        val fitted = ChordFollowCalibration(maxFlatness = 0.6)
        val recorder = recorder(calibration = fitted, knownKey = true)
        recorder.calibrationOffered = true
        recorder.play(40.0, following(0))
        val report = assertNotNull(recorder.report(44_100, "Ukulele"))
        assertEquals(ChordFollowCalibration.DEFAULTS_VERSION, report.defaultsVersion)
        assertEquals(fitted, report.calibration)
        assertTrue(report.calibrated)
        assertTrue(report.keyFromCalibration)
        assertEquals(0.0, report.keyFoundSeconds)
        assertEquals(2, report.capo)
        assertEquals(44_100, report.sampleRate)
        assertEquals("Ukulele", report.instrument)
        assertEquals(8, report.tabChords)
        assertEquals(4, report.distinctChords)
        assertTrue(report.calibrationOffered)
        assertFalse(report.calibrationStarted)
    }

    @Test
    fun recordsARealFollowerWithTheDefaults() {
        val recorder = recorder(knownKey = false)
        val follower = ChordFollower(sequence)
        var t = 0L
        repeat((40_000 / frameMs).toInt()) {
            val frame = sound()
            val state = follower.process(frame, t)
            recorder.add(frame, t, state, follower.lastFrameUse)
            t += frameMs
        }
        val report = assertNotNull(recorder.report(48_000, "Guitar"))
        assertFalse(report.calibrated)
        assertEquals(40.0, report.soundSeconds, 0.2)
        assertEquals(report.durationSeconds, report.listeningSeconds + report.followingSeconds + report.lostSeconds, 0.01)
    }
}
