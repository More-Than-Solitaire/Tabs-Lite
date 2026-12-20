package com.gbros.tabslite.audio

import com.gbros.tabslite.data.chord.ChordSequence
import com.gbros.tabslite.data.tab.TabContent
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.test.runTest
import kotlin.math.PI
import kotlin.math.sin
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/** Tests of [ChordFollowListener] */
class ChordFollowListenerTest {
    /** Like iOS's, it only knows the rate it records at once it has started */
    private class StartedMicrophone(private val windowCount: Int) : AudioInput {
        /** Whether [windows] is emitting, the only time [sampleRate] can be read */
        private var recording = false
        /** The window size of the last [windows] flow collected, 0 until one is */
        var windowSizeAsked = 0

        override val sampleRate: Int
            get() = if (recording) 44_100 else error("The sample rate isn't known before recording")

        override fun windows(windowSize: Int, hopSize: Int): Flow<FloatArray> = flow {
            windowSizeAsked = windowSize
            recording = true
            repeat(windowCount) { emit(FloatArray(windowSize)) }
            recording = false
        }
    }

    @Test
    fun readsTheSampleRateOnceRecording() = runTest {
        val microphone = StartedMicrophone(windowCount = 3)
        val sequence = ChordSequence.from(TabContent("{ch:G} {ch:C} {ch:D} {ch:G}").contentBlocks)

        val states = ChordFollowListener(microphone, sequence, capo = 0, startIndex = 0).states().toList()

        assertTrue(states.isNotEmpty())
        assertEquals(ChromaExtractor.DEFAULT_WINDOW_SIZE, microphone.windowSizeAsked)
    }

    /** 48 kHz windows of a G strummed every half second, loud for 3 seconds, then for 3 seconds quiet enough to be under [minRms] */
    private class LoudAndQuietMicrophone : AudioInput {
        override val sampleRate = 48_000

        /** The audio heard */
        private val audio = FloatArray(6 * sampleRate).also { audio ->
            val guitar = SyntheticGuitar(sampleRate)
            for (strum in 0 until 12) {
                guitar.strum(
                    audio, strum * sampleRate / 2, SyntheticGuitar.SHAPES.getValue("G"), length = sampleRate / 2,
                    amplitude = if (strum < 6) 0.1 else 0.002,
                )
            }
        }

        override fun windows(windowSize: Int, hopSize: Int): Flow<FloatArray> = flow {
            var start = 0
            while (start + windowSize <= audio.size) {
                emit(audio.copyOfRange(start, start + windowSize))
                start += hopSize
            }
        }
    }

    /** A calibration threshold between [LoudAndQuietMicrophone]'s two levels */
    private val minRms = 0.002

    @Test
    fun recordingLeavesTheFramesFollowingHearsAsTheyAre() = runTest {
        val plain = ChordFollowListener.chromaFrames(LoudAndQuietMicrophone(), minRms).toList()
        val recorded = ChordFollowListener.heardFrames(LoudAndQuietMicrophone(), minRms, ChordFollowRecording.FLOOR_RMS).toList()

        assertEquals(plain.size, recorded.size)
        plain.zip(recorded).forEach { (expected, heard) ->
            assertEquals(expected.second, heard.timeMs)
            assertTrue(expected.first.chroma.contentEquals(heard.frame.chroma))
            assertEquals(expected.first.rms, heard.frame.rms)
            assertEquals(expected.first.flux, heard.frame.flux)
            assertEquals(expected.first.flatness, heard.frame.flatness)
            assertEquals(expected.first.lowestHz, heard.frame.lowestHz)
        }
    }

    @Test
    fun recordingWorksOutFramesQuieterThanTheCalibrationsThreshold() = runTest {
        val recorded = ChordFollowListener.heardFrames(LoudAndQuietMicrophone(), minRms, ChordFollowRecording.FLOOR_RMS).toList()
        val quiet = recorded.filter { it.frame.rms in ChordFollowRecording.FLOOR_RMS..minRms }

        assertTrue(quiet.size > 20, "${quiet.size} quiet frames")
        assertTrue(quiet.all { it.frame.isSilent })
        // G's notes are pitch classes 7, 11 and 2
        val heardAsG = quiet.count { val ungated = it.ungated!!; !ungated.isSilent && ungated.chroma.indexOfMax() in setOf(7, 11, 2) }
        assertTrue(heardAsG > quiet.size / 2, "$heardAsG of ${quiet.size} quiet frames heard as G")
    }

    @Test
    fun withoutRecordingThereIsNoSecondExtractor() = runTest {
        assertTrue(ChordFollowListener.heardFrames(LoudAndQuietMicrophone(), minRms, null).toList().all { it.ungated == null })
    }

    /** The index of the largest value */
    private fun DoubleArray.indexOfMax(): Int = indices.maxBy { this[it] }
}
