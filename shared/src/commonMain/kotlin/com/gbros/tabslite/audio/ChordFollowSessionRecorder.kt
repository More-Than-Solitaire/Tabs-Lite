@file:OptIn(ExperimentalAtomicApi::class)

package com.gbros.tabslite.audio

import com.gbros.tabslite.data.chord.ChordSequence
import kotlin.concurrent.Volatile
import kotlin.concurrent.atomics.AtomicReference
import kotlin.concurrent.atomics.ExperimentalAtomicApi
import kotlin.concurrent.atomics.update

/**
 * Which tab's chords were followed, and as what, so a report can be lined up with the chords again: the tab's content
 * can't be rebuilt from its ID alone once it's been transposed or simplified.
 */
data class ChordFollowTab(
    /** The tab's ID */
    val tabId: String,
    /** Half steps the tab was transposed by */
    val transpose: Int,
    /** Whether its chords were simplified, so they aren't all the tab's own */
    val simplified: Boolean,
)

/**
 * How one stretch of chord following went in real use, uploaded so following can be improved. It holds no audio
 * and nothing about the user or their device; with no ground truth but the player's corrections, it can't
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
    /** The tab followed, or null if it wasn't known */
    val tab: ChordFollowTab? = null,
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
 * How well one stretch of chord following went, as anonymous numbers for usage metrics: shares are percentages of the
 * seconds of sound heard, and nothing identifies the tab or the user.
 */
data class ChordFollowSessionMetrics(
    /** Seconds of sound heard */
    val soundSeconds: Double,
    /** Seconds of sound until a key offset was first chosen, or null if none was */
    val keyFoundSeconds: Double?,
    /** How many times following switched from one key offset to another */
    val keySwitches: Int,
    /** Percent of the sound heard while working out the key */
    val listeningPercent: Double,
    /** Percent of the sound heard while following */
    val followingPercent: Double,
    /** Percent of the sound heard while lost */
    val lostPercent: Double,
    /** Percent of the sound heard while struggling (offered to calibrate) */
    val strugglingPercent: Double,
    /** Percent of the sound frames dropped as noise */
    val droppedNoisePercent: Double,
    /** Percent of the sound frames dropped as matching none of the song's chords */
    val droppedNoMatchPercent: Double,
    /** For each [SeekPrecision], how many times a minute of sound the player put the position right that way */
    val correctionsPerMinute: Map<SeekPrecision, Double>,
    /** The median time following took to place a frame, in ms */
    val frameMsMedian: Double,
    /** The 95th percentile of the time following took to place a frame, in ms */
    val frameMs95: Double,
    /** How many chords the tab has, repeats included */
    val tabChords: Int,
    /** Whether following used a calibration fitted to the player */
    val calibrated: Boolean,
    /** Whether the key offset was known from calibrating on this tab */
    val keyFromCalibration: Boolean,
    /** Percent of the chord changes followed with no restart of the chroma average since the one before; null with none */
    val changesWithoutResetPercent: Double? = null,
    /** Restarts of the chroma average per chord change followed; well above 1 means lone picked notes restart it; null with no changes */
    val smoothResetsPerChange: Double? = null,
    /** Percent of the chord lengths the tempo was learned from that included a pause; null if none were learned */
    val pausedTempoPercent: Double? = null,
    /** How many key switches counted a chord change across a tap or scroll as proof */
    val switchesCountedAcrossSeek: Int = 0,
    /** How many times following didn't switch to another key it found likelier, as it explained what was heard no better */
    val keySwitchesRefused: Int = 0,
    /**
     * Percent of the sound with a key chosen spent in a key neither without a capo nor with the tab's; null if none was
     * chosen. Players nearly always play one of those, so a high share is mostly following in the wrong key.
     */
    val unexpectedKeyPercent: Double? = null,
    /** On a tab with a capo, percent of the sound with a key chosen spent in the capo's key; null without a capo or a key chosen */
    val capoKeyPercent: Double? = null,
    /** Percent of the sound frames with a lowest note standing out, which tells chords with the same notes (D, D/F#) apart */
    val bassHeardPercent: Double = 0.0,
    /** Percent of the player's corrections that moved the position back, so following had run ahead; null with none */
    val correctionsBackPercent: Double? = null,
    /** Moves to the next chord held back because it sounded less like what was heard than the chord being played, per chord change; null with no changes */
    val heldMovesPerChange: Double? = null,
    /** Percent of taps after which the tapped chord wasn't heard within the grace for the last one ringing; null with no taps */
    val tapGraceTimeoutPercent: Double? = null,
    /** Percent of the chord lengths learned that were 2 to 4 times the shortest; null if none were learned */
    val tempoMultiplePercent: Double? = null,
    /** Percent of the chord lengths learned that were no whole multiple of the shortest; null if none were learned */
    val tempoOffGridPercent: Double? = null,
)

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
    /** The tab followed, or null if it isn't known */
    private val tab: ChordFollowTab? = null,
) {
    /** How many sound frames [ChordFollower.process] used in each [FrameUse] way */
    private val uses = IntArray(FrameUse.entries.size)
    /** How many sound frames were heard */
    private var soundFrames = 0
    /** Of [soundFrames], those with a lowest note standing out */
    private var bassFrames = 0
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
    /** Seconds of sound (not silence) in each [ChordFollowStatus], for the metrics' shares of the sound heard */
    private val soundStatusSeconds = DoubleArray(ChordFollowStatus.entries.size)
    /** As in [ChordFollowSessionReport.strugglingSeconds] */
    private var strugglingSeconds = 0.0
    /** Seconds of sound during which following was struggling */
    private var soundStrugglingSeconds = 0.0
    /** Seconds of sound with a key offset chosen */
    private var keyedSoundSeconds = 0.0
    /** Of [keyedSoundSeconds], those in a key offset neither 0 nor the tab's capo */
    private var unexpectedKeySoundSeconds = 0.0
    /** Of [keyedSoundSeconds], those in the tab's capo's key offset, when that isn't 0 */
    private var capoKeySoundSeconds = 0.0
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
    /** As in [ChordFollowSessionMetrics.keySwitches] */
    private var keySwitches = 0
    /** How long following took to place each frame, in ms, for the first [MAX_TIMED_FRAMES] */
    private val frameMs = DoubleArray(MAX_TIMED_FRAMES)
    /** How many of [frameMs] are filled */
    private var timedFrames = 0
    /** For each [SeekPrecision], how many times the player put the position right that way; changed from the UI */
    private val correctionCounts = AtomicReference(IntArray(SeekPrecision.entries.size))

    /** When the latest frame was heard, or null before the first */
    @Volatile
    private var lastTimeMs: Long? = null
    /** The chord following was on at the latest frame, or -1 before the first */
    @Volatile
    private var lastIndex = -1

    /** The player's corrections so far; replaced rather than changed, since they're added from the UI */
    private val correctionList = AtomicReference(emptyList<ChordFollowSessionReport.Correction>())

    /** The follower's counts of what may be costing accuracy, set from the thread listening; null before it starts */
    @Volatile
    var diagnostics: ChordFollowDiagnostics? = null

    /** As in [ChordFollowSessionReport.calibrationOffered] */
    @Volatile
    var calibrationOffered: Boolean = false
    /** As in [ChordFollowSessionReport.calibrationStarted] */
    @Volatile
    var calibrationStarted: Boolean = false

    /**
     * Records a frame heard at [timeMs], after which following was at [state], having used the frame as [use] and
     * taken [processingMs] to place it
     */
    fun add(frame: ChromaFrame, timeMs: Long, state: ChordFollowState, use: FrameUse, processingMs: Double = 0.0) {
        if (timedFrames < MAX_TIMED_FRAMES) frameMs[timedFrames++] = processingMs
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
            if (frame.lowestHz > 0) bassFrames++
            uses[use.ordinal]++
            soundSeconds += dt
            // the shares are of the sound heard, so silence (stopping to talk, say) mustn't count as following (it
            // reported up to 487%)
            soundStatusSeconds[state.status.ordinal] += dt
            if (state.struggling) soundStrugglingSeconds += dt
            state.keyOffset?.let { key ->
                keyedSoundSeconds += dt
                val capoKey = ((capo % 12) + 12) % 12
                when (key) {
                    0 -> {}
                    capoKey -> capoKeySoundSeconds += dt
                    else -> unexpectedKeySoundSeconds += dt
                }
            }
            if (tracing && !frame.isSilent) pitchRange.add(frame)
        }
        if (state.keyOffset != null) {
            if (keyOffset != null && keyOffset != state.keyOffset) keySwitches++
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
    fun correction(eventIndex: Int, precision: SeekPrecision = SeekPrecision.Scrolled) {
        val timeMs = lastTimeMs ?: return
        val first = firstTimeMs ?: return
        if (timeMs - first < CORRECTIONS_IGNORED_MS) return
        correctionCounts.update { counts -> counts.copyOf().also { it[precision.ordinal]++ } }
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
            tab = tab,
        )
    }

    /** What was recorded, as numbers for usage metrics; null if less than [MIN_METRICS_SOUND_SECONDS] of sound was heard */
    fun metrics(): ChordFollowSessionMetrics? {
        if (soundSeconds < MIN_METRICS_SOUND_SECONDS) return null
        val percent = { seconds: Double -> ChordFollowCalibrator.round1(seconds / soundSeconds * 100) }
        val framePercent = { use: FrameUse -> ChordFollowCalibrator.round1(ChordFollowCalibrator.share(uses[use.ordinal], soundFrames) * 100) }
        val minutes = soundSeconds / 60
        val counts = correctionCounts.load()
        val timed = frameMs.copyOf(timedFrames).sorted()
        val diagnostics = diagnostics
        val changes = diagnostics?.chordChanges ?: 0
        val tempoSamples = diagnostics?.tempoSamples ?: 0
        val taps = diagnostics?.tapGraces ?: 0
        val corrections = correctionList.load()
        return ChordFollowSessionMetrics(
            soundSeconds = ChordFollowCalibrator.round1(soundSeconds),
            keyFoundSeconds = keyFoundSeconds?.let(ChordFollowCalibrator::round1),
            keySwitches = keySwitches,
            listeningPercent = percent(soundStatusSeconds[ChordFollowStatus.Listening.ordinal]),
            followingPercent = percent(soundStatusSeconds[ChordFollowStatus.Following.ordinal]),
            lostPercent = percent(soundStatusSeconds[ChordFollowStatus.Lost.ordinal]),
            strugglingPercent = percent(soundStrugglingSeconds),
            droppedNoisePercent = framePercent(FrameUse.Noise),
            droppedNoMatchPercent = framePercent(FrameUse.NoMatch),
            correctionsPerMinute = SeekPrecision.entries.associateWith { ChordFollowCalibrator.round1(counts[it.ordinal] / minutes) },
            frameMsMedian = ChordFollowCalibrator.round3(ChordFollowCalibrator.percentile(timed, 0.5)),
            frameMs95 = ChordFollowCalibrator.round3(ChordFollowCalibrator.percentile(timed, 0.95)),
            tabChords = sequence.events.size,
            calibrated = calibration != ChordFollowCalibration.DEFAULT,
            keyFromCalibration = keyFromCalibration,
            changesWithoutResetPercent = diagnostics?.takeIf { changes > 0 }
                ?.let { ChordFollowCalibrator.round1(it.changesWithoutReset * 100.0 / changes) },
            smoothResetsPerChange = diagnostics?.takeIf { changes > 0 }
                ?.let { ChordFollowCalibrator.round1(it.smoothResets.toDouble() / changes) },
            pausedTempoPercent = diagnostics?.takeIf { tempoSamples > 0 }
                ?.let { ChordFollowCalibrator.round1(it.pausedTempoSamples * 100.0 / tempoSamples) },
            switchesCountedAcrossSeek = diagnostics?.switchesCountedAcrossSeek ?: 0,
            keySwitchesRefused = diagnostics?.keySwitchesRefused ?: 0,
            unexpectedKeyPercent = keyedSoundSeconds.takeIf { it > 0 }
                ?.let { ChordFollowCalibrator.round1(unexpectedKeySoundSeconds / it * 100) },
            bassHeardPercent = ChordFollowCalibrator.round1(ChordFollowCalibrator.share(bassFrames, soundFrames) * 100),
            capoKeyPercent = keyedSoundSeconds.takeIf { it > 0 && capo % 12 != 0 }
                ?.let { ChordFollowCalibrator.round1(capoKeySoundSeconds / it * 100) },
            correctionsBackPercent = corrections.takeIf { it.isNotEmpty() }
                ?.let { list -> ChordFollowCalibrator.round1(list.count { it.to < it.from } * 100.0 / list.size) },
            heldMovesPerChange = diagnostics?.takeIf { changes > 0 }
                ?.let { ChordFollowCalibrator.round1(it.heldMoves.toDouble() / changes) },
            tapGraceTimeoutPercent = diagnostics?.takeIf { taps > 0 }
                ?.let { ChordFollowCalibrator.round1(it.tapGracesTimedOut * 100.0 / taps) },
            tempoMultiplePercent = diagnostics?.takeIf { tempoSamples > 0 }
                ?.let { ChordFollowCalibrator.round1(it.tempoMultipleSamples * 100.0 / tempoSamples) },
            tempoOffGridPercent = diagnostics?.takeIf { tempoSamples > 0 }
                ?.let { ChordFollowCalibrator.round1(it.tempoOffGridSamples * 100.0 / tempoSamples) },
        )
    }

    companion object {
        /** Sessions with less sound than this, in seconds, aren't reported */
        const val MIN_SOUND_SECONDS = 30.0

        /** Sessions with less sound than this, in seconds, aren't counted in usage metrics: too short to say anything */
        const val MIN_METRICS_SOUND_SECONDS = 10.0

        /** At most this many frames' processing times are kept, about 20 minutes of them */
        private const val MAX_TIMED_FRAMES = 30_000

        /** At most this many corrections are reported, so the upload stays small */
        const val MAX_CORRECTIONS = 100

        /** Moves of the position in this many ms of audio from the start aren't corrections */
        const val CORRECTIONS_IGNORED_MS = 5_000L

        /** The longest time between frames counted, in ms, so a stall in the audio isn't counted as playing */
        private const val MAX_FRAME_MS = 500L
    }
}
