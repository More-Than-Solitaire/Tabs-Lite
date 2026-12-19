@file:OptIn(ExperimentalAtomicApi::class)

package com.gbros.tabslite.audio

import com.gbros.tabslite.data.chord.ChordSequence
import kotlin.concurrent.Volatile
import kotlin.concurrent.atomics.AtomicReference
import kotlin.concurrent.atomics.ExperimentalAtomicApi
import kotlin.concurrent.atomics.update

/**
 * How one stretch of chord following went in real use, uploaded so following can be improved. It holds no audio
 * and nothing about the user, their device or the tab; with no ground truth but the player's corrections, it can't
 * measure accuracy, so nothing in the app is changed from it.
 */
data class ChordFollowSessionReport(
    /** [ChordFollowCalibration.DEFAULTS_VERSION] when it was made */
    val defaultsVersion: Int,
    /** The calibration following used */
    val calibration: ChordFollowCalibration,
    /** Whether [calibration] was fitted to the player rather than [ChordFollowCalibration.DEFAULT] */
    val calibrated: Boolean,
    /** The tab's capo fret */
    val capo: Int,
    /** The last key offset following worked out, 0..11, or null if it never did */
    val keyOffset: Int?,
    /** Whether the key offset was known from calibrating on this tab, so it wasn't searched for */
    val keyFromCalibration: Boolean,
    /** The microphone's sample rate, in Hz */
    val sampleRate: Int,
    /** The instrument the user picked in the settings ([com.gbros.tabslite.data.chord.Instrument] name) */
    val instrument: String,
    /** How many chords the tab has, repeats included */
    val tabChords: Int,
    /** How many different chords the tab has */
    val distinctChords: Int,
    /** How many times the followed position moved, the player's corrections included */
    val chordChanges: Int,
    /** Seconds of audio heard, silence included */
    val durationSeconds: Double,
    /** Seconds of sound heard: louder than the quietest a calibration accepts */
    val soundSeconds: Double,
    /** Of the sound frames, the share 0..1 dropped as quieter than the calibration's quietest sound */
    val droppedSilent: Double,
    /** Of the sound frames, the share 0..1 dropped as noise */
    val droppedNoise: Double,
    /** Of the sound frames, the share 0..1 dropped as matching none of the song's chords */
    val droppedNoMatch: Double,
    /** Seconds of sound until the key offset was worked out, or null if it never was */
    val keyFoundSeconds: Double?,
    /** Seconds of audio spent working out the key ([ChordFollowStatus.Listening]) */
    val listeningSeconds: Double,
    /** Seconds of audio spent following */
    val followingSeconds: Double,
    /** Seconds of audio spent lost */
    val lostSeconds: Double,
    /** Whether following was struggling at any point */
    val struggled: Boolean,
    /** Seconds of audio during which following was struggling */
    val strugglingSeconds: Double,
    /** Each time the player put the position right by hand (at most [ChordFollowSessionRecorder.MAX_CORRECTIONS]) */
    val corrections: List<Correction>,
    /** Whether the app offered to calibrate during this session */
    val calibrationOffered: Boolean,
    /** Whether the player started calibrating, which ended this session */
    val calibrationStarted: Boolean,
    /** Where following was, every [ChordFollowCalibrator.TRACE_MS] (indexes into the tab's chords) */
    val positions: List<Int>,
    /** What range the instrument sounded in, over the first [ChordFollowCalibrator.MAX_TRACE_STEPS] trace steps */
    val pitchRange: ChordFollowCalibrationReport.PitchRange,
) {
    /** The player moved the position by hand: where following had them, and where they really were */
    data class Correction(
        /** Seconds of audio since the session started */
        val atSeconds: Double,
        /** The chord following was on just before (index into the tab's chords) */
        val from: Int,
        /** The chord the player moved it to */
        val to: Int,
    )
}

/**
 * Builds a [ChordFollowSessionReport] while following runs, without keeping the audio. [add] is called from the
 * thread listening and the rest from any one other; call [report] only once [add] has stopped.
 */
class ChordFollowSessionRecorder(
    /** The chords being followed */
    private val sequence: ChordSequence,
    /** The tab's capo fret */
    private val capo: Int,
    /** The calibration following uses */
    private val calibration: ChordFollowCalibration,
    /** Whether the key offset was known from calibrating, so following didn't search for it */
    private val keyFromCalibration: Boolean,
) {
    /** How many sound frames [ChordFollower.process] used in each [FrameUse] way */
    private val uses = IntArray(FrameUse.entries.size)
    /** How many sound frames were heard */
    private var soundFrames = 0
    /** As in [ChordFollowSessionReport.durationSeconds] */
    private var durationSeconds = 0.0
    /** As in [ChordFollowSessionReport.soundSeconds] */
    private var soundSeconds = 0.0
    /** As in [ChordFollowSessionReport.keyFoundSeconds] */
    private var keyFoundSeconds: Double? = null
    /** The last key offset worked out, or null */
    private var keyOffset: Int? = null
    /** Seconds of audio in each [ChordFollowStatus] */
    private val statusSeconds = DoubleArray(ChordFollowStatus.entries.size)
    /** As in [ChordFollowSessionReport.strugglingSeconds] */
    private var strugglingSeconds = 0.0
    /** As in [ChordFollowSessionReport.struggled] */
    private var struggled = false
    /** As in [ChordFollowSessionReport.chordChanges] */
    private var chordChanges = 0
    /** As in [ChordFollowSessionReport.positions] */
    private val positions = mutableListOf<Int>()
    /** When the next trace step is due, or null before the first frame */
    private var nextTraceMs: Long? = null
    /** The pitch range of the sound frames while the trace runs */
    private val pitchRange = PitchRangeAccumulator()
    /** When the first frame was heard, or null before it */
    private var firstTimeMs: Long? = null

    /** When the latest frame was heard, or null before the first */
    @Volatile
    private var lastTimeMs: Long? = null
    /** The chord following was on at the latest frame, or -1 before the first */
    @Volatile
    private var lastIndex = -1

    /** The player's corrections so far; replaced rather than changed, since they're added from the UI */
    private val correctionList = AtomicReference(emptyList<ChordFollowSessionReport.Correction>())

    /** As in [ChordFollowSessionReport.calibrationOffered] */
    @Volatile
    var calibrationOffered: Boolean = false
    /** As in [ChordFollowSessionReport.calibrationStarted] */
    @Volatile
    var calibrationStarted: Boolean = false

    /** Records a frame heard at [timeMs], after which following was at [state], having used the frame as [use] */
    fun add(frame: ChromaFrame, timeMs: Long, state: ChordFollowState, use: FrameUse) {
        val dt = lastTimeMs?.let { (timeMs - it).coerceIn(0, MAX_FRAME_MS) / 1000.0 } ?: 0.0
        if (firstTimeMs == null) firstTimeMs = timeMs
        lastTimeMs = timeMs
        durationSeconds += dt
        statusSeconds[state.status.ordinal] += dt
        if (state.struggling) {
            struggled = true
            strugglingSeconds += dt
        }
        if (lastIndex >= 0 && state.eventIndex != lastIndex) chordChanges++
        lastIndex = state.eventIndex

        val tracing = positions.size < ChordFollowCalibrator.MAX_TRACE_STEPS
        // the listener's frames quieter than the calibration's quietest sound have no chroma, but still their
        // level, so sound is judged by level alone, or droppedSilent would always be 0
        if (frame.rms >= ChordFollowCalibrator.QUIETEST_RMS) {
            soundFrames++
            uses[use.ordinal]++
            soundSeconds += dt
            if (tracing && !frame.isSilent) pitchRange.add(frame)
        }
        if (state.keyOffset != null) {
            keyOffset = state.keyOffset
            if (keyFoundSeconds == null) keyFoundSeconds = soundSeconds
        }

        val due = nextTraceMs ?: timeMs
        if (tracing && timeMs >= due) {
            positions.add(state.eventIndex)
            nextTraceMs = due + ChordFollowCalibrator.TRACE_MS
        }
    }

    /**
     * The player put the position right by hand, to the chord at [eventIndex]; ignored in the first
     * [CORRECTIONS_IGNORED_MS] of audio, when the screen sets the position itself as following starts
     */
    fun correction(eventIndex: Int) {
        val timeMs = lastTimeMs ?: return
        val first = firstTimeMs ?: return
        if (timeMs - first < CORRECTIONS_IGNORED_MS) return
        val correction = ChordFollowSessionReport.Correction(
            atSeconds = ChordFollowCalibrator.round3((timeMs - first) / 1000.0),
            from = lastIndex,
            to = eventIndex,
        )
        correctionList.update { if (it.size >= MAX_CORRECTIONS) it else it + correction }
    }

    /**
     * What was recorded, with the microphone's [sampleRate] (Hz) and the [instrument] picked; null if less than
     * [MIN_SOUND_SECONDS] of sound was heard, too little to say anything.
     */
    fun report(sampleRate: Int, instrument: String): ChordFollowSessionReport? {
        if (soundSeconds < MIN_SOUND_SECONDS) return null
        val round3 = ChordFollowCalibrator::round3
        return ChordFollowSessionReport(
            defaultsVersion = ChordFollowCalibration.DEFAULTS_VERSION,
            calibration = calibration,
            calibrated = calibration != ChordFollowCalibration.DEFAULT,
            capo = capo,
            keyOffset = keyOffset,
            keyFromCalibration = keyFromCalibration,
            sampleRate = sampleRate,
            instrument = instrument,
            tabChords = sequence.events.size,
            distinctChords = sequence.distinctChords.size,
            chordChanges = chordChanges,
            durationSeconds = round3(durationSeconds),
            soundSeconds = round3(soundSeconds),
            droppedSilent = ChordFollowCalibrator.share(uses[FrameUse.Silent.ordinal], soundFrames),
            droppedNoise = ChordFollowCalibrator.share(uses[FrameUse.Noise.ordinal], soundFrames),
            droppedNoMatch = ChordFollowCalibrator.share(uses[FrameUse.NoMatch.ordinal], soundFrames),
            keyFoundSeconds = keyFoundSeconds?.let(round3),
            listeningSeconds = round3(statusSeconds[ChordFollowStatus.Listening.ordinal]),
            followingSeconds = round3(statusSeconds[ChordFollowStatus.Following.ordinal]),
            lostSeconds = round3(statusSeconds[ChordFollowStatus.Lost.ordinal]),
            struggled = struggled,
            strugglingSeconds = round3(strugglingSeconds),
            corrections = correctionList.load(),
            calibrationOffered = calibrationOffered,
            calibrationStarted = calibrationStarted,
            positions = positions.toList(),
            pitchRange = pitchRange.result(),
        )
    }

    companion object {
        /** Sessions with less sound than this, in seconds, aren't reported */
        const val MIN_SOUND_SECONDS = 30.0

        /** At most this many corrections are reported, so the upload stays small */
        const val MAX_CORRECTIONS = 100

        /** Moves of the position in this many ms of audio from the start aren't corrections */
        const val CORRECTIONS_IGNORED_MS = 5_000L

        /** The longest time between frames counted, in ms, so a stall in the audio isn't counted as playing */
        private const val MAX_FRAME_MS = 500L
    }
}
