package com.gbros.tabslite.audio

import com.gbros.tabslite.data.chord.ChordSequence
import com.gbros.tabslite.data.tab.TabContent
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.test.runTest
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
}
