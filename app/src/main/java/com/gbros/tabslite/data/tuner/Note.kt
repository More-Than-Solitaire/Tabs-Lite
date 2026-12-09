package com.gbros.tabslite.data.tuner

import com.gbros.tabslite.data.chord.ChordNotation
import com.gbros.tabslite.data.chord.PianoChord
import kotlin.math.log2
import kotlin.math.pow
import kotlin.math.roundToInt

/**
 * Helpers for converting between MIDI note numbers, frequencies and note names. MIDI note 69 is
 * A4, and middle C (C4) is 60.
 */
object Note {
    const val A4_MIDI = 69
    const val DEFAULT_A4_HZ = 440.0
    const val MIN_A4_HZ = 415.0
    const val MAX_A4_HZ = 466.0

    /**
     * The frequency in Hz of a (possibly fractional) MIDI note
     */
    fun frequency(midi: Double, a4Hz: Double = DEFAULT_A4_HZ): Double = a4Hz * 2.0.pow((midi - A4_MIDI) / 12.0)

    /**
     * The frequency in Hz of a MIDI note
     */
    fun frequency(midi: Int, a4Hz: Double = DEFAULT_A4_HZ): Double = frequency(midi.toDouble(), a4Hz)

    /**
     * The fractional MIDI note for a frequency (e.g. 69.1 is 10 cents sharp of A4)
     */
    fun midiFromFrequency(hz: Double, a4Hz: Double = DEFAULT_A4_HZ): Double = A4_MIDI + 12.0 * log2(hz / a4Hz)

    /**
     * The nearest whole MIDI note to a frequency
     */
    fun nearestMidi(hz: Double, a4Hz: Double = DEFAULT_A4_HZ): Int = midiFromFrequency(hz, a4Hz).roundToInt()

    /**
     * How many cents [hz] is away from [targetMidi]. Positive is sharp, negative is flat.
     */
    fun cents(hz: Double, targetMidi: Int, a4Hz: Double = DEFAULT_A4_HZ): Double = 1200.0 * log2(hz / frequency(targetMidi, a4Hz))

    /**
     * The note name without an octave in [notation], e.g. "A" or "C#" (or "La", "Do#")
     */
    fun name(midi: Int, useFlats: Boolean, notation: ChordNotation = ChordNotation.English): String =
        notation.display(PianoChord.noteName(midi, useFlats))

    /**
     * The scientific pitch notation octave of a MIDI note (C4 = middle C)
     */
    fun octave(midi: Int): Int = Math.floorDiv(midi, 12) - 1

    /**
     * The note name with octave, e.g. "E2"
     */
    fun nameWithOctave(midi: Int, useFlats: Boolean, notation: ChordNotation = ChordNotation.English): String =
        name(midi, useFlats, notation) + octave(midi)
}
