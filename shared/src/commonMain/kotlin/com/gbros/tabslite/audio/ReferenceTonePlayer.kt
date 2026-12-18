package com.gbros.tabslite.audio

import com.gbros.tabslite.utilities.AppLog
import com.gbros.tabslite.utilities.TAG
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlin.concurrent.Volatile
import kotlin.math.PI
import kotlin.math.exp
import kotlin.math.min
import kotlin.math.sin

/**
 * Built from decaying harmonics (rather than a Karplus-Strong delay line) so its pitch is exact; building
 * and playing a tone are too slow for the main thread, so both run on [dispatcher].
 */
class ReferenceTonePlayer(
    /** The speaker */
    private val output: AudioOutput,
    /** Where tones are built and handed to [output] */
    private val dispatcher: CoroutineDispatcher,
    /** The sample rate of the tones, in Hz */
    private val sampleRate: Int = 44100,
) {
    /** Keeps the speaker's calls in order, and guards [cache] */
    private val lock = Mutex()

    /** The last [CACHED_TONES] tones built, by frequency and length, least recently used first */
    private val cache = LinkedHashMap<Pair<Double, Int>, FloatArray>()

    /** For tests */
    var synthesized: Int = 0
        private set

    /** Whether [close] was called, after which no tone plays */
    @Volatile
    private var closed = false

    /**
     * Stops any tone that's already playing. If the calling coroutine is cancelled before the tone
     * starts, or the player is [closed][close], it doesn't play.
     */
    suspend fun play(hz: Double, durationMs: Int = DURATION_MS) = withContext(dispatcher) {
        lock.withLock {
            try {
                val samples = tone(hz, durationMs)
                currentCoroutineContext().ensureActive()
                if (closed) return@withLock
                output.play(samples, sampleRate)
                // closed while the tone was starting: close's stop may have come first
                if (closed) output.stop()
            } catch (ex: CancellationException) {
                throw ex
            } catch (ex: Exception) {
                AppLog.w(TAG, "Couldn't play reference tone: ${ex.message}", ex)
            }
        }
    }

    /** After any tone that's being started */
    suspend fun stop() = withContext(dispatcher) {
        lock.withLock { output.stop() }
    }

    /**
     * For a thread that can't wait (when the screen is closed). A tone that's starting stops as soon
     * as it has started.
     */
    fun close() {
        closed = true
        output.stop()
    }

    /** The tone at [hz] lasting [durationMs], from [cache] or built */
    private fun tone(hz: Double, durationMs: Int): FloatArray {
        val key = hz to durationMs
        cache.remove(key)?.let { samples ->
            cache[key] = samples // most recently used last
            return samples
        }
        val samples = synthesize(hz, durationMs)
        synthesized++
        cache[key] = samples
        while (cache.size > CACHED_TONES) cache.remove(cache.keys.first())
        return samples
    }

    /** Builds a tone at [hz] lasting [durationMs], as mono samples */
    private fun synthesize(hz: Double, durationMs: Int): FloatArray {
        val count = sampleRate * durationMs / 1000
        val attack = sampleRate * 5 / 1000
        val release = sampleRate * 80 / 1000
        val nyquist = sampleRate / 2.0
        val out = FloatArray(count)
        for (harmonic in 1..HARMONIC_AMPLITUDES.size) {
            val f = hz * harmonic
            if (f >= nyquist) break
            val amplitude = HARMONIC_AMPLITUDES[harmonic - 1]
            val decayPerSample = (1.2 + harmonic * 0.9) / sampleRate
            val step = 2.0 * PI * f / sampleRate
            for (i in 0 until count) {
                out[i] += (amplitude * exp(-decayPerSample * i) * sin(step * i)).toFloat()
            }
        }
        for (i in 0 until count) {
            val envelope = min(1.0, i.toDouble() / attack) * min(1.0, (count - i).toDouble() / release)
            out[i] = (out[i] * envelope * GAIN).toFloat()
        }
        return out
    }

    private companion object {
        /** How long a tone lasts unless [play] is told otherwise, in ms */
        const val DURATION_MS = 2500

        /** Enough for every string of a 7-string guitar and a chromatic note, about 440 kB each */
        const val CACHED_TONES = 8
        /** What the summed harmonics are scaled by */
        const val GAIN = 0.45
        /** The starting amplitude of each harmonic, from the fundamental up */
        val HARMONIC_AMPLITUDES = doubleArrayOf(1.0, 0.6, 0.4, 0.25, 0.18, 0.12, 0.08, 0.05)
    }
}

/**
 * [ReferenceTonePlayer] calls it off the main thread, one call at a time (except [stop] when the
 * screen is closed).
 */
interface AudioOutput {
    /** Mono [samples] (-1 to 1), played once, stopping anything this output is playing */
    fun play(samples: FloatArray, sampleRate: Int)

    /** Stops playing, if anything is */
    fun stop()
}
