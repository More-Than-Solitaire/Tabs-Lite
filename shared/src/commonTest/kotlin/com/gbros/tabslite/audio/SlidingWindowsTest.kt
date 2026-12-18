package com.gbros.tabslite.audio

import kotlin.test.Test
import kotlin.test.assertEquals

/** Tests of [SlidingWindows] */
class SlidingWindowsTest {
    @Test
    fun windowsOverlapByTheHopWhateverTheChunkSizes() {
        val windows = mutableListOf<List<Float>>()
        val sliding = SlidingWindows(windowSize = 4, hopSize = 2) { windows += it.toList() }

        sliding.add(floatArrayOf(1f))
        sliding.add(floatArrayOf(2f, 3f, 4f))
        sliding.add(floatArrayOf(5f, 6f, 7f))

        assertEquals(
            listOf(
                listOf(0f, 0f, 1f, 2f),
                listOf(1f, 2f, 3f, 4f),
                listOf(3f, 4f, 5f, 6f),
            ),
            windows,
        )
    }
}
