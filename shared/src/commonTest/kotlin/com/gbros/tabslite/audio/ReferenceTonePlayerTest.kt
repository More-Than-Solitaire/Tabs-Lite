package com.gbros.tabslite.audio

import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotSame
import kotlin.test.assertSame
import kotlin.test.assertTrue

/** Tests of [ReferenceTonePlayer] */
@OptIn(ExperimentalCoroutinesApi::class)
class ReferenceTonePlayerTest {
    /** An [AudioOutput] that records what it's asked to play and how often it's stopped */
    private class Speaker : AudioOutput {
        /** The samples of each [play] call, in order */
        val played = mutableListOf<FloatArray>()
        /** How many times [stop] was called */
        var stops = 0

        override fun play(samples: FloatArray, sampleRate: Int) {
            played += samples
        }

        override fun stop() {
            stops++
        }
    }

    @Test
    fun aToneIsBuiltAndPlayedOnTheGivenDispatcher() = runTest {
        val speaker = Speaker()
        val audio = StandardTestDispatcher(testScheduler)
        val player = ReferenceTonePlayer(speaker, audio)

        launch { player.play(440.0) }
        testScheduler.runCurrent()

        assertEquals(1, speaker.played.size)
        assertEquals(1, player.synthesized)
        assertTrue(speaker.played.single().any { it != 0f })
    }

    @Test
    fun aToneIsOnlyBuiltOnce() = runTest {
        val speaker = Speaker()
        val player = ReferenceTonePlayer(speaker, StandardTestDispatcher(testScheduler))

        player.play(82.41)
        player.play(110.0)
        player.play(82.41)

        assertEquals(3, speaker.played.size)
        assertEquals(2, player.synthesized)
        assertSame(speaker.played[0], speaker.played[2])
        assertNotSame(speaker.played[0], speaker.played[1])
    }

    @Test
    fun onlyTheLastFewTonesAreKept() = runTest {
        val speaker = Speaker()
        val player = ReferenceTonePlayer(speaker, StandardTestDispatcher(testScheduler))

        for (note in 0 until 10) player.play(110.0 + note, durationMs = 10)
        player.play(110.0, durationMs = 10)

        assertEquals(11, player.synthesized) // the first one was dropped, so it's built again
    }

    @Test
    fun aCancelledToneDoesntPlay() = runTest {
        val speaker = Speaker()
        val player = ReferenceTonePlayer(speaker, StandardTestDispatcher(testScheduler))

        val tone = launch { player.play(440.0) }
        tone.cancel()
        player.stop()

        assertEquals(0, speaker.played.size)
        assertEquals(1, speaker.stops)
    }

    @Test
    fun aClosedPlayerPlaysNothing() = runTest {
        val speaker = Speaker()
        val player = ReferenceTonePlayer(speaker, StandardTestDispatcher(testScheduler))

        player.close()
        player.play(440.0)

        assertEquals(0, speaker.played.size)
    }
}
