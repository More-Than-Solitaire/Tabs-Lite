package com.gbros.tabslite.testing

import com.gbros.tabslite.audio.AudioInput
import com.gbros.tabslite.data.tuner.Note
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flow
import kotlin.math.PI
import kotlin.math.sin
import kotlin.random.Random

/** A microphone that hears a guitar's A string as someone turns its peg, always a little flat */
internal class FlatGuitar : AudioInput {
    override val sampleRate: Int = 48_000

    override fun windows(windowSize: Int, hopSize: Int): Flow<FloatArray> = flow {
        var seconds = 0.0
        while (true) {
            // from 22 to 6 cents flat and back, so it's never in tune
            val hz = Note.frequency(A_STRING + (-14 + 8 * sin(seconds * 1.5)) / 100)
            emit(FloatArray(windowSize) { i -> (0.5 * sin(2 * PI * hz * i / sampleRate)).toFloat() })
            delay(hopSize * 1000L / sampleRate)
            seconds += hopSize.toDouble() / sampleRate
        }
    }

    private companion object {
        /** The A string's MIDI note */
        const val A_STRING = 45.0
    }
}

/**
 * A microphone that hears only noise, in which chord following can't tell where the player is, and hears it [SPEED] times as fast as it sounds
 * so that it takes seconds rather than half a minute to hear enough to offer calibrating, or to finish it.
 */
internal class NoisyRoom : AudioInput {
    override val sampleRate: Int = 48_000

    override fun windows(windowSize: Int, hopSize: Int): Flow<FloatArray> = flow {
        // the same every time
        val random = Random(7)
        while (true) {
            emit(FloatArray(windowSize) { random.nextFloat() - 0.5f })
            delay(hopSize * 1000L / sampleRate / SPEED)
        }
    }

    private companion object {
        /** How many times as fast as it sounds it's heard */
        const val SPEED = 4
    }
}
