package com.gbros.tabslite.audio

import com.gbros.tabslite.data.tuner.Note
import com.gbros.tabslite.data.tuner.TunerMode
import kotlin.math.abs
import kotlin.math.floor

/**
 * What the tuner shows for one audio frame
 *
 * @param hz The detected (smoothed) frequency
 * @param targetMidi The note being tuned to
 * @param cents How far the pitch is from [targetMidi]. Positive is sharp.
 * @param stringIndex The index of the target string in the tuning, or null in chromatic mode
 * @param inTune Whether the pitch has stayed close to the target long enough to count as tuned
 */
data class TunerReading(
    val hz: Double,
    val targetMidi: Int,
    val cents: Double,
    val stringIndex: Int?,
    val inTune: Boolean,
) {
    /** Not in tune yet, but within [ALMOST_IN_TUNE_CENTS] of it; the screens show "almost" (iOS mirrors this) */
    val almostInTune: Boolean get() = !inTune && abs(cents) <= ALMOST_IN_TUNE_CENTS

    companion object {
        const val ALMOST_IN_TUNE_CENTS = 5.0
    }
}

/**
 * Turns raw per-frame pitch detections into a steady reading: drops unclear frames, rejects
 * one-off octave jumps with a short median filter, picks the target note or string with
 * hysteresis so it doesn't flicker between neighbors, and smooths the cents value.
 */
class PitchTracker(
    private val minClarity: Double = DEFAULT_MIN_CLARITY,
    private val holdMs: Long = DEFAULT_HOLD_MS,
    private val inTuneCents: Double = DEFAULT_IN_TUNE_CENTS,
    private val inTuneHoldMs: Long = DEFAULT_IN_TUNE_HOLD_MS,
) {
    var a4Hz: Double = Note.DEFAULT_A4_HZ
    var mode: TunerMode = TunerMode.Auto
        set(value) {
            if (field != value) reset()
            field = value
        }
    var strings: List<Int> = emptyList()
        set(value) {
            if (field != value) {
                reset()
                tuned.clear()
            }
            field = value
        }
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
     * In Manual mode, whether the note heard may be the last selected string, tuned to the same note
     * as this one, rather than this one. It can't tune this one until it has stopped, or until the
     * note is out of tune, as the other string usually is.
     */
    private var stillRinging = false

    private val recentMidi = ArrayDeque<Double>()
    private var lastReading: TunerReading? = null
    private var lastValidMs: Long? = null
    private var currentTarget: Int? = null
    private var currentStringIndex: Int? = null
    private var smoothedCents: Double = 0.0
    private var inTuneSinceMs: Long? = null
    private val tuned = mutableSetOf<Int>()

    /**
     * The indices of the strings that have been in tune since [strings] last changed. In Auto mode,
     * of several strings tuned to the same note (a 12-string's unison courses, or a tuning that
     * repeats a note), the tracker picks one that isn't tuned yet, so each of them can be tuned.
     */
    val tunedStrings: Set<Int> get() = tuned

    /**
     * Forget the current note, e.g. after the tuning or mode changes
     */
    fun reset() {
        recentMidi.clear()
        lastReading = null
        currentTarget = null
        currentStringIndex = null
        inTuneSinceMs = null
    }

    /**
     * Process one frame's detection.
     *
     * @param result The detected pitch, or null if nothing was detected
     * @param timeMs A monotonic timestamp for the frame
     * @return The reading to show, or null if there's nothing to show (silence)
     */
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

    /** The last note has stopped */
    private fun startAfresh() {
        reset()
        stillRinging = false
    }

    private fun isStale(timeMs: Long): Boolean = lastValidMs.let { it == null || timeMs - it > holdMs }

    /**
     * The string closest to [midi], preferring the current string unless another is clearly closer.
     *
     * Several strings can share the nearest note. Of those, the current string is kept until it's
     * tuned and stops ringing in tune; then one that isn't tuned yet is picked. So once one string
     * of a pair is tuned, the next pluck of that note (after silence, or out of tune, as the other
     * string usually is) moves on to the other string. A string that keeps ringing in tune never
     * marks the other one tuned, since the tuner can't tell two strings on the same note apart.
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
        const val DEFAULT_MIN_CLARITY = 0.85
        const val DEFAULT_HOLD_MS = 400L
        const val DEFAULT_IN_TUNE_CENTS = 3.0
        const val DEFAULT_IN_TUNE_HOLD_MS = 600L

        private const val MEDIAN_SIZE = 5
        private const val SMOOTHING = 0.35
        private const val NOTE_HYSTERESIS = 0.6
        private const val STRING_HYSTERESIS = 0.5
    }
}
