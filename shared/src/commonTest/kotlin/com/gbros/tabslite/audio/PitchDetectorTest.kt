package com.gbros.tabslite.audio

import com.gbros.tabslite.data.tuner.Note
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlin.test.Test
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.exp
import kotlin.math.pow
import kotlin.math.sin
import kotlin.random.Random

/** Tests of [PitchDetector] */
class PitchDetectorTest {
    /** Sample rate of the synthesized audio, in Hz */
    private val sampleRate = 48000

    /** [size] samples of a sine wave at [hz] */
    private fun sine(hz: Double, size: Int, amplitude: Double = 0.5): FloatArray =
        FloatArray(size) { (amplitude * sin(2 * PI * hz * it / sampleRate)).toFloat() }

    /** A plucked-string-like tone with the 2nd and 3rd harmonics stronger than the fundamental, which is what usually causes octave errors */
    private fun pluck(hz: Double, size: Int): FloatArray {
        val harmonicAmplitudes = doubleArrayOf(0.25, 0.4, 0.35, 0.2, 0.15, 0.1, 0.08, 0.05)
        return FloatArray(size) { i ->
            var v = 0.0
            for (h in harmonicAmplitudes.indices) {
                val f = hz * (h + 1)
                if (f < sampleRate / 2) v += harmonicAmplitudes[h] * sin(2 * PI * f * i / sampleRate + h)
            }
            (v * 0.6 * exp(-i / (sampleRate * 2.0))).toFloat()
        }
    }

    /** How far [detected] is from [expected], in cents either way */
    private fun centsOff(detected: Double, expected: Double) = abs(1200 * kotlin.math.log2(detected / expected))

    /** Asserts that a [PitchDetector] with [windowSize] finds a pitch within [toleranceCents] of [expectedHz] in [samples] */
    private fun assertDetects(expectedHz: Double, samples: FloatArray, windowSize: Int, toleranceCents: Double = 1.0) {
        val result = PitchDetector(sampleRate, windowSize).detect(samples)
        assertNotNull(result, "No pitch detected for $expectedHz Hz")
        val off = centsOff(result!!.hz, expectedHz)
        assertTrue(off <= toleranceCents, "Expected $expectedHz Hz, got ${result.hz} Hz ($off cents off)")
    }

    @Test
    fun detectsPureSines() {
        for (midi in listOf(40, 45, 55, 64, 67, 81)) { // E2, A2, G3, E4, G4, A5
            val hz = Note.frequency(midi)
            assertDetects(hz, sine(hz, 4096), 4096)
        }
    }

    @Test
    fun detectsLowBassWithLargerWindow() {
        val b0 = Note.frequency(23)
        assertDetects(b0, sine(b0, 8192), 8192)
        val e1 = Note.frequency(28)
        assertDetects(e1, pluck(e1, 8192), 8192)
    }

    @Test
    fun detectsABaritoneGuitarsLowAWithTheNormalWindow() {
        // A1, the lowest string of baritone guitar A Standard: above the tuner's 50 Hz large-window threshold
        val a1 = Note.frequency(33)
        assertDetects(a1, pluck(a1, 4096), 4096)
    }

    @Test
    fun noOctaveErrorsOnHarmonicRichTones() {
        for (midi in listOf(40, 45, 50, 55, 59, 64, 69, 76)) {
            val hz = Note.frequency(midi)
            assertDetects(hz, pluck(hz, 4096), 4096, toleranceCents = 2.0)
        }
    }

    @Test
    fun detectsSlightlyOutOfTuneNotes() {
        val target = Note.frequency(45) // A2
        val flat = target * 2.0.pow(-12.0 / 1200)
        val result = PitchDetector(sampleRate, 4096).detect(pluck(flat, 4096))
        assertNotNull(result)
        assertEquals(-12.0, Note.cents(result!!.hz, 45), 1.0)
    }

    @Test
    fun toleratesNoise() {
        val random = Random(42)
        val hz = Note.frequency(50) // D3
        val samples = pluck(hz, 4096)
        for (i in samples.indices) samples[i] += ((random.nextDouble() - 0.5) * 0.05).toFloat()
        assertDetects(hz, samples, 4096, toleranceCents = 3.0)
    }

    @Test
    fun silenceReturnsNull() {
        assertNull(PitchDetector(sampleRate, 4096).detect(FloatArray(4096)))
        assertNull(PitchDetector(sampleRate, 4096).detect(sine(110.0, 4096, amplitude = 0.0005)))
    }

    @Test
    fun whiteNoiseIsNotClear() {
        val random = Random(7)
        val noise = FloatArray(4096) { ((random.nextDouble() - 0.5) * 0.5).toFloat() }
        val result = PitchDetector(sampleRate, 4096).detect(noise)
        assertTrue(result == null || result.clarity < PitchTracker.DEFAULT_MIN_CLARITY, "Noise detected as a clear pitch: $result")
    }
}
