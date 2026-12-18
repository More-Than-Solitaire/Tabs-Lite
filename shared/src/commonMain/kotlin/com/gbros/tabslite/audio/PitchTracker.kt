package com.gbros.tabslite.audio

import com.gbros.tabslite.data.tuner.Note
import com.gbros.tabslite.data.tuner.TunerMode
import kotlin.math.abs
import kotlin.math.floor

/** [cents] from [targetMidi] is positive when sharp; [stringIndex] is null in chromatic mode. */
data class TunerReading(
    /** The detected frequency, smoothed, in Hz */
    val hz: Double,
    /** The MIDI note being tuned to */
    val targetMidi: Int,
    /** How far the pitch is from [targetMidi], smoothed */
    val cents: Double,
    /** The index of the target string in the tuning, or null in chromatic mode or without strings */
    val stringIndex: Int?,
    /** Whether the pitch has stayed close to the target long enough to count as tuned */
    val inTune: Boolean,
) {
    /** The screens show "almost" (iOS mirrors this) */
    val almostInTune: Boolean get() = !inTune && abs(cents) <= ALMOST_IN_TUNE_CENTS

    companion object {
        /** A reading that isn't in tune but is within this many cents of it is almost in tune */
        const val ALMOST_IN_TUNE_CENTS = 5.0
    }
}

/**
 * Rejects one-off octave jumps with a short median filter, and picks the target note or string with
 * hysteresis so it doesn't flicker between neighbors.
 */
class PitchTracker(
    /** Detections with a lower [PitchDetector.Result.clarity] are treated as nothing heard */
    private val minClarity: Double = DEFAULT_MIN_CLARITY,
    /** How long after the last clear detection the reading is dropped, in ms */
    private val holdMs: Long = DEFAULT_HOLD_MS,
    /** How close to the target, in cents, counts as in tune */
    private val inTuneCents: Double = DEFAULT_IN_TUNE_CENTS,
    /** How long the pitch must stay that close to count as in tune, in ms */
    private val inTuneHoldMs: Long = DEFAULT_IN_TUNE_HOLD_MS,
) {
    /** The frequency of A4 that notes are measured against, in Hz */
    var a4Hz: Double = Note.DEFAULT_A4_HZ
    /** Which note to tune to; changing it forgets the current note */
    var mode: TunerMode = TunerMode.Auto
        set(value) {
            if (field != value) reset()
            field = value
        }
    /** The tuning's notes as MIDI numbers; changing them forgets the current note and [tunedStrings] */
    var strings: List<Int> = emptyList()
        set(value) {
            if (field != value) {
                reset()
                tuned.clear()
            }
            field = value
        }
    /** The index in [strings] of the string to tune in Manual mode */
    var selectedString: Int = 0
        set(value) {
            if (field != value) {
                // the other string of a pair on the same note may still be ringing
                stillRinging = field in tuned && strings.getOrNull(field) == strings.getOrNull(value)
                reset()
            }
            field = value
        }

    /**
     * In Manual mode, the note heard may be the last selected string, tuned to the same note; it can't
     * tune this one until it has stopped, or until the note is out of tune.
     */
    private var stillRinging = false

    /** The latest pitches as MIDI numbers, for the median filter */
    private val recentMidi = ArrayDeque<Double>()
    /** The last reading, shown again (not in tune) through unclear frames; null after a reset */
    private var lastReading: TunerReading? = null
    /** When the last clear detection was, or null before the first */
    private var lastValidMs: Long? = null
    /** The MIDI note being tuned to, or null after a reset */
    private var currentTarget: Int? = null
    /** The index of the string being tuned, or null without one or after a reset */
    private var currentStringIndex: Int? = null
    /** How far the pitch is from the target, in cents, smoothed */
    private var smoothedCents: Double = 0.0
    /** When the pitch came within [inTuneCents] of the target, or null if it isn't counted as close */
    private var inTuneSinceMs: Long? = null
    /** Backs [tunedStrings] */
    private val tuned = mutableSetOf<Int>()

    /**
     * Since [strings] last changed. In Auto mode, of several strings tuned to the same note, the
     * tracker picks one that isn't tuned yet, so each of them can be tuned.
     */
    val tunedStrings: Set<Int> get() = tuned

    /** Forgets the current note, e.g. after the tuning or mode changes */
    fun reset() {
        recentMidi.clear()
        lastReading = null
        currentTarget = null
        currentStringIndex = null
        inTuneSinceMs = null
    }

    /** [timeMs] is monotonic. Returns null if there's nothing to show (silence). */
    fun process(result: PitchDetector.Result?, timeMs: Long): TunerReading? {
        if (result == null || result.clarity < minClarity) {
            if (isStale(timeMs)) startAfresh()
            inTuneSinceMs = null
            return lastReading?.copy(inTune = false)
        }

        if (isStale(timeMs)) startAfresh()
        lastValidMs = timeMs

        recentMidi.addLast(Note.midiFromFrequency(result.hz, a4Hz))
        while (recentMidi.size > MEDIAN_SIZE) recentMidi.removeFirst()
        val midi = recentMidi.sorted()[recentMidi.size / 2]

        val previousTarget = currentTarget
        val stringIndex: Int?
        val target: Int
        when {
            mode == TunerMode.Chromatic || strings.isEmpty() -> {
                val kept = currentTarget
                target = if (kept != null && currentStringIndex == null && abs(midi - kept) < NOTE_HYSTERESIS) kept else floor(midi + 0.5).toInt()
                stringIndex = null
            }
            mode == TunerMode.Manual -> {
                stringIndex = selectedString.coerceIn(strings.indices)
                target = strings[stringIndex]
            }
            else -> {
                stringIndex = nearestString(midi)
                target = strings[stringIndex]
            }
        }

        val cents = (midi - target) * 100.0
        if (target != previousTarget || stringIndex != currentStringIndex) {
            smoothedCents = cents
            inTuneSinceMs = null
        } else {
            smoothedCents += SMOOTHING * (cents - smoothedCents)
        }
        currentTarget = target
        currentStringIndex = stringIndex

        if (abs(smoothedCents) > inTuneCents) {
            inTuneSinceMs = null
            stillRinging = false
        } else if (inTuneSinceMs == null && !stillRinging) {
            inTuneSinceMs = timeMs
        }
        val inTune = inTuneSinceMs?.let { timeMs - it >= inTuneHoldMs } ?: false
        if (inTune && stringIndex != null) tuned += stringIndex

        val reading = TunerReading(
            hz = Note.frequency(target + smoothedCents / 100.0, a4Hz),
            targetMidi = target,
            cents = smoothedCents,
            stringIndex = stringIndex,
            inTune = inTune,
        )
        lastReading = reading
        return reading
    }

    /** Forgets the last note, which has stopped */
    private fun startAfresh() {
        reset()
        stillRinging = false
    }

    /** Whether there's been no clear detection in the last [holdMs] */
    private fun isStale(timeMs: Long): Boolean = lastValidMs.let { it == null || timeMs - it > holdMs }

    /**
     * A string that keeps ringing in tune never marks the other one tuned, since the tuner can't
     * tell two strings on the same note apart.
     */
    private fun nearestString(midi: Double): Int {
        val bestDistance = strings.minOf { abs(midi - it) }
        val nearest = strings.indices.filter { abs(midi - strings[it]) == bestDistance }
        val current = currentStringIndex?.takeIf { it in strings.indices }
        val best = when {
            current != null && current in nearest && (current !in tuned || inTuneSinceMs != null) -> current
            else -> nearest.firstOrNull { it !in tuned } ?: current?.takeIf { it in nearest } ?: nearest.first()
        }
        if (current != null && strings[current] != strings[best]) {
            val currentDistance = abs(midi - strings[current])
            if (currentDistance - bestDistance < STRING_HYSTERESIS) return current
        }
        return best
    }

    companion object {
        /** The default [minClarity] */
        const val DEFAULT_MIN_CLARITY = 0.85
        /** The default [holdMs] */
        const val DEFAULT_HOLD_MS = 400L
        /** The default [inTuneCents] */
        const val DEFAULT_IN_TUNE_CENTS = 3.0
        /** The default [inTuneHoldMs] */
        const val DEFAULT_IN_TUNE_HOLD_MS = 600L

        /** How many of the latest pitches the median filter takes */
        private const val MEDIAN_SIZE = 5
        /** How far each detection moves [smoothedCents] towards its value, from 0 to 1 */
        private const val SMOOTHING = 0.35
        /** In chromatic mode, the note is kept until the pitch is this many semitones from it */
        private const val NOTE_HYSTERESIS = 0.6
        /** In Auto mode, another string's note must be this many semitones closer to switch to it */
        private const val STRING_HYSTERESIS = 0.5
    }
}
