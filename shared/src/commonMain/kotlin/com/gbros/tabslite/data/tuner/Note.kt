package com.gbros.tabslite.data.tuner

import com.gbros.tabslite.data.chord.ChordNotation
import com.gbros.tabslite.data.chord.PianoChord
import kotlin.math.log2
import kotlin.math.pow
import kotlin.math.roundToInt

/** MIDI note 69 is A4, and middle C (C4) is 60. */
object Note {
    /** The MIDI note of A4 */
    const val A4_MIDI = 69
    /** A4's frequency in Hz unless the tuner setting changes it */
    const val DEFAULT_A4_HZ = 440.0
    /** The lowest A4 frequency the tuner setting allows, in Hz */
    const val MIN_A4_HZ = 415.0
    /** The highest A4 frequency the tuner setting allows, in Hz */
    const val MAX_A4_HZ = 466.0

    /** In Hz */
    fun frequency(midi: Double, a4Hz: Double = DEFAULT_A4_HZ): Double = a4Hz * 2.0.pow((midi - A4_MIDI) / 12.0)

    /** In Hz */
    fun frequency(midi: Int, a4Hz: Double = DEFAULT_A4_HZ): Double = frequency(midi.toDouble(), a4Hz)

    /** Fractional, e.g. 69.1 is 10 cents sharp of A4 */
    fun midiFromFrequency(hz: Double, a4Hz: Double = DEFAULT_A4_HZ): Double = A4_MIDI + 12.0 * log2(hz / a4Hz)

    /** The nearest whole MIDI note to [hz] */
    fun nearestMidi(hz: Double, a4Hz: Double = DEFAULT_A4_HZ): Int = midiFromFrequency(hz, a4Hz).roundToInt()

    /** Positive is sharp, negative is flat */
    fun cents(hz: Double, targetMidi: Int, a4Hz: Double = DEFAULT_A4_HZ): Double = 1200.0 * log2(hz / frequency(targetMidi, a4Hz))

    /** The note name without an octave in [notation], e.g. "A" or "C#" (or "La", "Do#") */
    fun name(midi: Int, useFlats: Boolean, notation: ChordNotation = ChordNotation.English): String =
        notation.display(PianoChord.noteName(midi, useFlats))

    /** In scientific pitch notation (C4 = middle C) */
    fun octave(midi: Int): Int = midi.floorDiv(12) - 1

    /** The note name with its octave, e.g. "E2" */
    fun nameWithOctave(midi: Int, useFlats: Boolean, notation: ChordNotation = ChordNotation.English): String =
        name(midi, useFlats, notation) + octave(midi)
}
