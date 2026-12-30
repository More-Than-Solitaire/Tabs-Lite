package com.gbros.tabslite.audio

import com.gbros.tabslite.data.chord.ChordSequence
import com.gbros.tabslite.data.tab.TabContent
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** Tests of [ChordFollowReplay] on recordings of a made-up player */
class ChordFollowReplayTest {
    /** Eight chords, four of them different */
    private val sequence = ChordSequence.from(
        TabContent("[Verse]\n{ch:C} {ch:G} {ch:Am} {ch:F}\n{ch:C} {ch:G} {ch:F} {ch:C}").contentBlocks
    )

    /** What's heard while the chord at [index] is played */
    private fun frame(index: Int): ChromaFrame {
        val chord = sequence.events[index]
        return ChromaFrame(ChordTemplate.of(chord.pitchClasses, chord.root, chord.bass, 0, ChordFollowCalibration.DEFAULT), 0.05, 0.0, 0.05)
    }

    /**
     * A session following a player who holds each chord for two seconds, through the real follower, with taps on
     * the chords [tapped], half a second apart from [tapAtMs]
     */
    private fun session(
        calibration: ChordFollowCalibration = ChordFollowCalibration.DEFAULT,
        tapped: List<Int> = emptyList(),
        tapAtMs: Long = 0,
    ): ChordFollowRecording {
        val recorder = ChordFollowFrameRecorder(
            ChordFollowRecording.FOLLOWING, sequence, 0, calibration, null, 0, ChordFollowTab("t1", 0, false),
        )
        val follower = ChordFollower(sequence, 0, 0, calibration)
        var taps = 0
        for (i in 1..370) {
            val timeMs = i * 43L
            if (taps < tapped.size && timeMs >= tapAtMs + taps * 500) {
                follower.seek(tapped[taps])
                recorder.seek(timeMs, tapped[taps], SeekPrecision.Exact)
                taps++
            }
            val frame = frame((timeMs / 2000).toInt().coerceAtMost(7))
            recorder.add(frame, timeMs, follower.process(frame, timeMs).eventIndex)
        }
        return ChordFollowRecording.fromFile(recorder.recording(48_000, "Guitar").toFile())
    }

    @Test
    fun aSessionIsFollowedAsThePhoneDid() {
        val score = ChordFollowReplay.replay("a", session()).session!!
        assertTrue("same place ${score.samePlacePercent}", score.samePlacePercent > 97)
        assertEquals(0, score.keyOffset)
        assertFalse(score.unexpectedKey)
        assertTrue(score.moves.isEmpty())
    }

    @Test
    fun aTapSaysHowFarAheadFollowingWas() {
        // at 11 s the player is on the sixth chord, and says they're on the second
        val move = ChordFollowReplay.replay("a", session(tapped = listOf(1), tapAtMs = 11_000)).session!!.moves.single()
        assertEquals(4, move.ahead)
        assertEquals(4, move.phoneAhead)
        assertTrue(move.isTap)
        assertTrue(ChordFollowReplay.isWrong(move.ahead))
        assertFalse(ChordFollowReplay.isWrong(1))
    }

    @Test
    fun tapsPuttingATapRightAreOneMove() {
        // tapped the wrong chord first: only where they meant counts, from where following was before both
        val move = ChordFollowReplay.replay("a", session(tapped = listOf(0, 1), tapAtMs = 11_000)).session!!.moves.single()
        assertEquals(4, move.ahead)
    }

    @Test
    fun aCalibrationIsScoredAsTheAppScoresIt() {
        val calibration = ChordCalibrationRecording(sequence, 0, ChordFollowTab("t1", 0, false))
        for (i in 1..370) {
            val timeMs = i * 43L
            calibration.add(frame((timeMs / 2000).toInt().coerceAtMost(7)), timeMs)
            if ((timeMs + 43) / 2000 > timeMs / 2000 && timeMs < 15_000) calibration.next()
        }
        val expected = ChordFollowCalibrator.replay(calibration, ChordFollowCalibrator.labels(calibration), 0, ChordFollowCalibration.DEFAULT)
        val recording = ChordFollowFrameRecorder.ofCalibration(calibration, 0, ChordFollowCalibration.DEFAULT, 48_000, "Guitar")!!
        val score = ChordFollowReplay.replay("a", ChordFollowRecording.fromFile(recording.toFile())).calibration!!
        assertTrue("accuracy ${score.accuracy}", score.accuracy > 0.5)
        assertEquals(expected.accuracy, score.accuracy, 0.01)
        assertEquals(expected.missedChanges, score.missedChanges, 0.001)
    }

    @Test
    fun onlyPlayersOnTheDefaultsAreReplayedWithTodaysDefaults() {
        assertEquals(ChordFollowCalibration.DEFAULT, ChordFollowReplay.calibrationFor(session()))
        val fitted = ChordFollowCalibration.DEFAULT.copy(toneWeight = 0.65)
        assertEquals(fitted, ChordFollowReplay.calibrationFor(session(fitted)))
    }

    @Test
    fun theCurrentDefaultsAreKnown() {
        // a change to the defaults needs a new DEFAULTS_VERSION, with its values added to PAST_DEFAULTS
        assertEquals(ChordFollowCalibration.DEFAULT, ChordFollowReplay.PAST_DEFAULTS[ChordFollowCalibration.DEFAULTS_VERSION])
    }

    @Test
    fun aSessionWithoutTapsIsNotReportedAsRight() {
        // players don't tap every time it's wrong, only when it's far off (ANDROID-BJ)
        val report = replayReport(listOf(ChordFollowReplay.replay("a", session())))
        assertTrue(report, "no taps" in report)
        assertTrue(report, "not known to be right: 1 of 1" in report)
        assertFalse(report, "0/0" in report)
    }

    @Test
    fun theReportShowsWhatChanged() {
        val now = listOf(ChordFollowReplay.replay("a", session()), ChordFollowReplay.replay("new", session()))
        val before = listOf(now[0].copy(session = now[0].session!!.copy(lostPercent = 40.0)))
        val report = replayReport(now, before)
        assertTrue(report, "(was 40%)" in report)
        assertTrue(report, "the 1 recordings in both" in report)
        assertFalse(replayReport(now), "was 40%" in replayReport(now))
    }
}
