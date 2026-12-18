package com.gbros.tabslite.audio

import com.gbros.tabslite.data.tuner.Note
import com.gbros.tabslite.data.tuner.TunerMode
import kotlin.math.abs
import kotlin.math.floor

/** [cents] from [targetMidi] is positive when sharp; [stringIndex] is null in chromatic mode. */
data class TunerReading(
    val hz: Double,
    val targetMidi: Int,
    val cents: Double,
    val stringIndex: Int?,
    val inTune: Boolean,
) {
    /** The screens show "almost" (iOS mirrors this) */
    val almostInTune: Boolean get() = !inTune && abs(cents) <= ALMOST_IN_TUNE_CENTS

    companion object {
        const val ALMOST_IN_TUNE_CENTS = 5.0
    }
}

/**
 * Rejects one-off octave jumps with a short median filter, and picks the target note or string with
 * hysteresis so it doesn't flicker between neighbors.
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
     * In Manual mode, the note heard may be the last selected string, tuned to the same note; it can't
     * tune this one until it has stopped, or until the note is out of tune.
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
     * Since [strings] last changed. In Auto mode, of several strings tuned to the same note, the
     * tracker picks one that isn't tuned yet, so each of them can be tuned.
     */
    val tunedStrings: Set<Int> get() = tuned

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

    private fun startAfresh() {
        reset()
        stillRinging = false
    }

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
