package com.gbros.tabslite.audio

import com.gbros.tabslite.data.tuner.Note
import kotlin.random.Random

/** Strummed guitar chords from Karplus-Strong plucked strings, for testing audio analysis without recordings */
class SyntheticGuitar(private val sampleRate: Int, seed: Int = 1) {
    /** Seeded random numbers for the noise each plucked string starts from */
    private val random = Random(seed)

    /**
     * Adds [midiNotes] strummed in the order given, 5 ms apart, into [out] from sample [start];
     * they ring until [length] samples after [start], fading out over the last 5 ms
     */
    fun strum(out: FloatArray, start: Int, midiNotes: List<Int>, length: Int = out.size - start, amplitude: Double = 0.1) {
        val end = minOf(out.size, start + length)
        val fade = sampleRate / 200
        midiNotes.forEachIndexed { string, midi ->
            val period = (sampleRate / Note.frequency(midi)).toInt()
            val buffer = DoubleArray(period) { random.nextDouble(-1.0, 1.0) }
            var index = 0
            for (i in start + string * sampleRate / 200 until end) {
                val next = (index + 1) % period
                val gain = if (end - i < fade) (end - i).toDouble() / fade else 1.0
                out[i] += (buffer[index] * amplitude * gain).toFloat()
                buffer[index] = 0.996 * 0.5 * (buffer[index] + buffer[next])
                index = next
            }
        }
    }

    companion object {
        /** Open chord shapes in standard tuning, as MIDI notes */
        val SHAPES = mapOf(
            "G" to listOf(43, 47, 50, 55, 59, 67),
            "C" to listOf(48, 52, 55, 60, 64),
            "Am" to listOf(45, 52, 57, 60, 64),
            "D" to listOf(50, 57, 62, 66),
            "Em" to listOf(40, 47, 52, 55, 59, 64),
            "E" to listOf(40, 47, 52, 56, 59, 64),
            "F" to listOf(41, 48, 53, 57, 60, 65),
        )
    }
}
