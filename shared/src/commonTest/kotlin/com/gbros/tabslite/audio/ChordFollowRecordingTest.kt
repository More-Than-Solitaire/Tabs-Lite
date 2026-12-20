package com.gbros.tabslite.audio

import com.gbros.tabslite.data.chord.ChordSequence
import com.gbros.tabslite.data.tab.TabContent
import kotlin.math.abs
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/** Tests of [ChordFollowFrameRecorder] and [ChordFollowRecording]'s frame encoding */
class ChordFollowRecordingTest {
    /** Eight chords, four of them different */
    private val sequence = ChordSequence.from(
        TabContent("[Verse]\n{ch:C} {ch:G} {ch:Am} {ch:F}\n{ch:C} {ch:G} {ch:F} {ch:C}").contentBlocks
    )

    /** A recorder for [sequence] on a tab transposed up two */
    private fun recorder() = ChordFollowFrameRecorder(
        ChordFollowRecording.FOLLOWING, sequence, capo = 2, calibration = ChordFollowCalibration.DEFAULT, knownKeyOffset = null, startIndex = 0,
        tab = ChordFollowTab("t1", transpose = 2, simplified = false),
    )

    /** A frame with every value set to something that isn't on the encoding's grid */
    private fun frame(i: Int) = ChromaFrame(
        DoubleArray(12) { (it + i) % 12 / 11.3 },
        rms = 0.0123 * (i + 1),
        flux = 0.000_345 * (i + 1),
        flatness = 0.371,
        lowestHz = 98.37 + i,
        highestHz = 1318.51,
        octaveEnergy = DoubleArray(ChromaExtractor.OCTAVE_BANDS) { it / 7.1 },
    )

    @Test
    fun framesComeBackCloseToWhatWasHeard() {
        val recorder = recorder()
        val heard = (0 until 50).map { frame(it) to 43L * (it + 1) }
        heard.forEachIndexed { i, (frame, timeMs) -> recorder.add(frame, timeMs, followedIndex = i % 8) }
        val recording = recorder.recording(48_000, "Guitar")
        assertEquals(50, recording.frameCount)
        assertEquals(50 * ChordFollowRecording.FRAME_BYTES, recording.frames.size)

        val decoded = ChordFollowRecording.decodeFrames(recording.frames)
        assertEquals(heard.map { it.second }, decoded.map { it.timeMs })
        assertEquals(List(50) { it % 8 }, decoded.map { it.followedIndex })
        heard.zip(decoded).forEach { (original, back) ->
            val (a, b) = original.first to back.frame
            for (pc in 0 until 12) assertEquals(a.chroma[pc], b.chroma[pc], 0.5 / 255)
            assertTrue(abs(b.rms / a.rms - 1) < 0.001, "rms ${a.rms} came back as ${b.rms}")
            assertTrue(abs(b.flux / a.flux - 1) < 0.001, "flux ${a.flux} came back as ${b.flux}")
            assertEquals(a.flatness, b.flatness, 0.5 / 255)
            assertEquals(a.lowestHz, b.lowestHz, 0.05)
            assertEquals(a.highestHz, b.highestHz, 0.05)
            for (o in 0 until ChromaExtractor.OCTAVE_BANDS) assertEquals(a.octaveEnergy[o], b.octaveEnergy[o], 0.5 / 255)
        }
    }

    @Test
    fun aRecordingComesBackFromItsFile() {
        val recorder = recorder()
        recorder.lastVisible(43, 3)
        recorder.add(frame(0), 43, followedIndex = 0)
        recorder.seek(86, 5, SeekPrecision.Near)
        recorder.add(frame(1), 86, followedIndex = 5)
        val recording = recorder.recording(44_100, "Ukulele")

        val back = ChordFollowRecording.fromFile(recording.toFile())
        assertEquals(recording.formatVersion, back.formatVersion)
        assertEquals(recording.kind, back.kind)
        assertEquals(recording.floorRms, back.floorRms)
        assertEquals(recording.defaultsVersion, back.defaultsVersion)
        assertEquals(recording.calibration, back.calibration)
        assertEquals(recording.capo, back.capo)
        assertEquals(recording.knownKeyOffset, back.knownKeyOffset)
        assertEquals(recording.startIndex, back.startIndex)
        assertEquals(recording.sampleRate, back.sampleRate)
        assertEquals(recording.instrument, back.instrument)
        assertEquals(recording.tab, back.tab)
        assertEquals(recording.chordNames, back.chordNames)
        assertEquals(recording.chordLines, back.chordLines)
        assertEquals(recording.sectionStarts, back.sectionStarts)
        assertEquals(recording.frameCount, back.frameCount)
        assertTrue(recording.frames.contentEquals(back.frames))
        assertEquals(recording.events, back.events)
        assertEquals(recording.eventsDropped, back.eventsDropped)
    }

    @Test
    fun silenceComesBackSilent() {
        val recorder = recorder()
        recorder.add(ChromaFrame(DoubleArray(12), rms = 0.0, flux = 0.0, flatness = 1.0), 43)
        val decoded = ChordFollowRecording.decodeFrames(recorder.recording(48_000, "Guitar").frames).single()
        assertEquals(null, decoded.followedIndex)
        val back = decoded.frame
        assertTrue(back.isSilent)
        assertEquals(0.0, back.rms)
        assertEquals(0.0, back.lowestHz)
    }

    @Test
    fun keepsTheChordsAndOnlyChangesToTheLastChordOnScreen() {
        val recorder = recorder()
        recorder.lastVisible(43, 3)
        recorder.add(frame(0), 43)
        recorder.lastVisible(86, 3)
        recorder.seek(86, 5, SeekPrecision.Near)
        recorder.lastVisible(86, -1)
        recorder.add(frame(1), 86)
        val recording = recorder.recording(44_100, "Ukulele")
        assertEquals(
            listOf(
                ChordFollowRecording.Event(43, 3, ChordFollowRecording.VISIBLE),
                ChordFollowRecording.Event(86, 5, "Near"),
                ChordFollowRecording.Event(86, -1, ChordFollowRecording.VISIBLE),
            ),
            recording.events,
        )
        assertEquals(listOf("C", "G", "Am", "F", "C", "G", "F", "C"), recording.chordNames)
        assertEquals(listOf(1, 1, 1, 1, 2, 2, 2, 2), recording.chordLines)
        assertEquals(sequence.sectionStarts, recording.sectionStarts)
        assertEquals(ChordFollowTab("t1", 2, false), recording.tab)
        assertEquals(ChordFollowRecording.FOLLOWING, recording.kind)
        assertEquals(ChordFollowRecording.FLOOR_RMS, recording.floorRms)
    }

    @Test
    fun aCalibrationIsRecordedWithThePlayersMoves() {
        val calibration = ChordCalibrationRecording(sequence, 2, ChordFollowTab("t1", 0, false))
        calibration.setPosition(1)
        calibration.add(frame(0), 43)
        calibration.next()
        calibration.add(frame(1), 86)
        calibration.add(frame(2), 129)
        calibration.next()
        calibration.add(frame(3), 172)

        val recording = ChordFollowFrameRecorder.ofCalibration(calibration, 0, ChordFollowCalibration.DEFAULT, 48_000, "Guitar")!!
        assertEquals(ChordFollowRecording.CALIBRATION, recording.kind)
        assertEquals(1, recording.startIndex)
        assertEquals(null, recording.knownKeyOffset)
        assertEquals(4, recording.frameCount)
        assertEquals(
            listOf(ChordFollowRecording.Event(43, 2, ChordFollowRecording.POSITION), ChordFollowRecording.Event(129, 3, ChordFollowRecording.POSITION)),
            recording.events,
        )
        assertTrue(ChordFollowRecording.decodeFrames(recording.frames).all { it.followedIndex == null })
    }

    @Test
    fun aCalibrationWithoutItsTabIsNotRecorded() {
        val calibration = ChordCalibrationRecording(sequence, 0)
        calibration.add(frame(0), 43)
        assertEquals(null, ChordFollowFrameRecorder.ofCalibration(calibration, 0, ChordFollowCalibration.DEFAULT, 48_000, "Guitar"))
    }

    @Test
    fun stopsAfterTenMinutes() {
        val recorder = recorder()
        recorder.add(frame(0), ChordFollowRecording.MAX_MS)
        recorder.add(frame(1), ChordFollowRecording.MAX_MS + 43)
        recorder.seek(ChordFollowRecording.MAX_MS + 86, 2, SeekPrecision.Exact)
        recorder.add(frame(2), ChordFollowRecording.MAX_MS + 86)
        val recording = recorder.recording(48_000, "Guitar")
        assertEquals(1, recording.frameCount)
        assertTrue(recording.events.isEmpty())
    }
}
