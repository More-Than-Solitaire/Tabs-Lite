@file:OptIn(ExperimentalAtomicApi::class)

package com.gbros.tabslite.audio

import com.gbros.tabslite.data.chord.ChordEvent
import com.gbros.tabslite.data.chord.ChordSequence
import kotlin.concurrent.Volatile
import kotlin.concurrent.atomics.AtomicReference
import kotlin.concurrent.atomics.ExperimentalAtomicApi
import kotlin.math.roundToInt

/**
 * What was heard while the player calibrated chord following from chord [startIndex] of [sequence], and when they moved to each chord.
 * [add] is called from the thread listening and the rest from any one other; read [frames] only once [add] has stopped.
 */
class ChordCalibrationRecording(
    /** The chords being played */
    val sequence: ChordSequence,
    startIndex: Int,
    /** The tab being played, or null if it isn't known */
    val tab: ChordFollowTab? = null,
) {
    /** Each frame heard, in order, with when it was heard in ms */
    internal val frames = mutableListOf<Pair<ChromaFrame, Long>>()

    /**
     * When the player moved to each chord, in ms on the frames' clock, with its index in [sequence]; replaced
     * rather than changed, since it's read while listening and written from the UI
     */
    private val changeList = AtomicReference(listOf(Long.MIN_VALUE to startIndex.coerceIn(0, sequence.events.size - 1)))

    /** As in [changeList] */
    internal val changes: List<Pair<Long, Int>> get() = changeList.load()

    /** When the latest frame was heard, or null before the first */
    @Volatile
    var lastTimeMs: Long? = null
        private set

    /** The chord the player said they're on */
    val eventIndex: Int get() = changes.last().second

    /** How many times the player moved to the next chord */
    @Volatile
    var chordChanges: Int = 0
        private set

    /** Seconds of sound heard: louder than the quietest a calibration accepts */
    @Volatile
    var soundSeconds: Double = 0.0
        private set

    /** Whether there's enough to fit a calibration to */
    val canFinish: Boolean get() = chordChanges >= MIN_CHORD_CHANGES && soundSeconds >= MIN_SOUND_SECONDS

    /** Records a frame heard at [timeMs] */
    fun add(frame: ChromaFrame, timeMs: Long) {
        frames.lastOrNull()?.let { (last, lastMs) ->
            if (last.rms >= ChordFollowCalibrator.QUIETEST_RMS) soundSeconds += (timeMs - lastMs).coerceIn(0, 500) / 1000.0
        }
        frames.add(frame to timeMs)
        lastTimeMs = timeMs
    }

    /**
     * The player moved on to the next chord just now: the next one with a different name, since a chord written
     * several times in a row (G G G G) is one chord to play. Does nothing on the last chord.
     */
    fun next() {
        val next = nextDifferentChord(eventIndex) ?: return
        moveTo(next)
        chordChanges++
    }

    /** The index in [sequence] of the first chord after [index] with a different name, or null if there's none */
    fun nextDifferentChord(index: Int): Int? {
        val events = sequence.events
        return (index + 1 until events.size).firstOrNull { events[it].name != events[index].name }
    }

    /** The player says they're on the chord at [index] (they tapped it or scrolled to it) */
    fun setPosition(index: Int) = moveTo(index.coerceIn(0, sequence.events.size - 1))

    /** Records the move to [index] as happening at the latest frame */
    private fun moveTo(index: Int) {
        val now = lastTimeMs ?: Long.MIN_VALUE
        // a move before any new audio replaces the last one, so its frames aren't labelled twice
        val kept = changes.let { if (it.size > 1 && it.last().first == now) it.dropLast(1) else it }
        changeList.store(kept + (now to index))
    }

    companion object {
        /** The fewest moves to the next chord a calibration needs */
        const val MIN_CHORD_CHANGES = 6

        /** The fewest seconds of sound a calibration needs */
        const val MIN_SOUND_SECONDS = 20.0
    }
}

/**
 * The result of calibrating: [calibration] is worth using only if [improved]. Accuracies are the share of
 * frames, from 0 to 1, on which following the recording ends up on the chord the player said they were on.
 */
data class ChordFollowCalibrationResult(
    /** The calibration fitted to the recording */
    val calibration: ChordFollowCalibration,
    /** Semitones between the chords as shown and as played, 0..11 */
    val keyOffset: Int,
    /** How well the calibration in use before followed the recording */
    val accuracyBefore: Double,
    /** How well [ChordFollowCalibration.DEFAULT] followed it */
    val accuracyDefault: Double,
    /** How well [calibration] followed it */
    val accuracyAfter: Double,
    /** What's uploaded to improve the defaults: numbers about the recording, never the audio */
    val report: ChordFollowCalibrationReport,
) {
    /** Whether [calibration] follows the recording clearly better than the one in use before, as [report]'s `applied` says */
    val improved: Boolean get() = report.applied
}

/** What a calibration found, uploaded so the defaults can be improved; it holds no audio and nothing about the user */
data class ChordFollowCalibrationReport(
    /** [ChordFollowCalibration.DEFAULTS_VERSION] when it was made */
    val defaultsVersion: Int,
    /** The fitted calibration */
    val calibration: ChordFollowCalibration,
    /** Whether the app started using it */
    val applied: Boolean,
    /** As in [ChordFollowCalibrationResult] */
    val accuracyBefore: Double,
    /** As in [ChordFollowCalibrationResult] */
    val accuracyDefault: Double,
    /** As in [ChordFollowCalibrationResult] */
    val accuracyAfter: Double,
    /** The tab's capo fret */
    val capo: Int,
    /** Semitones between the chords as shown and as played, 0..11 */
    val keyOffset: Int,
    /** Seconds of sound heard */
    val soundSeconds: Double,
    /** Frames used to fit it */
    val frames: Int,
    /** How many times the player moved to the next chord */
    val chordChanges: Int,
    /** The 10th, 50th and 90th percentiles of the frames' RMS level */
    val rmsPercentiles: List<Double>,
    /** The 10th, 50th and 90th percentiles of the frames' spectral flatness */
    val flatnessPercentiles: List<Double>,
    /** The 10th, 50th and 90th percentiles of each frame's best match with the song's chords, with the default templates */
    val bestMatchPercentiles: List<Double>,
    /** The same for the chord being played */
    val playedMatchPercentiles: List<Double>,
    /** For each chord played (at most [ChordFollowCalibrator.MAX_REPORTED_CHORDS]), what was heard */
    val chords: List<Chord>,
    /** How following went replaying the recording with [ChordFollowCalibration.DEFAULT] */
    val defaultReplay: Replay,
    /** The same with [calibration] */
    val fittedReplay: Replay,
    /** The chord the player said they were on, every [ChordFollowCalibrator.TRACE_MS], to compare with [Replay.positions] */
    val tappedPositions: List<Int>,
    /** The 10th, 50th and 90th percentiles of the seconds between the player's moves to the next chord */
    val chordSecondsPercentiles: List<Double>,
    /** How many chords the tab has, repeats included */
    val tabChords: Int,
    /** How many different chords the tab has */
    val distinctChords: Int,
    /** The microphone's sample rate, in Hz */
    val sampleRate: Int,
    /** The instrument the user picked in the settings ([com.gbros.tabslite.data.chord.Instrument] name) */
    val instrument: String,
    /** What range the instrument being played sounds in, to check it against [instrument] */
    val pitchRange: PitchRange,
    /** The tab played, or null if it wasn't known */
    val tab: ChordFollowTab? = null,
) {
    /** The range of what was heard while playing: a ukulele has nothing below middle C, a bass or 7-string a lot below low E */
    data class PitchRange(
        /** The share of the sound in each octave from 30 Hz ([ChromaExtractor.OCTAVE_BANDS], to 3840 Hz), averaged over the frames */
        val octaveEnergy: List<Double>,
        /** The 10th, 50th and 90th percentiles of each frame's lowest strong note, in Hz (75 Hz up) */
        val lowestHzPercentiles: List<Double>,
        /** The same for each frame's highest strong note (up to 2200 Hz) */
        val highestHzPercentiles: List<Double>,
    )

    /** How following a replay of the recording went with one calibration: how to tell whether accuracy measures the right thing */
    data class Replay(
        /** The share of labelled sound frames, 0..1, on which it was on the chord the player was on */
        val accuracy: Double,
        /** Of the sound frames, the share 0..1 dropped as quieter than the calibration's quietest sound */
        val droppedSilent: Double,
        /** Of the sound frames, the share 0..1 dropped as noise */
        val droppedNoise: Double,
        /** Of the sound frames, the share 0..1 dropped as matching none of the song's chords */
        val droppedNoMatch: Double,
        /** Seconds of sound until it worked out the key, or null if it never did */
        val keyFoundSeconds: Double?,
        /** The 50th and 90th percentiles of seconds from each chord change to following being on that chord, over those it reached */
        val landingSecondsPercentiles: List<Double>,
        /** The share 0..1 of chord changes it never reached before the next one */
        val missedChanges: Double,
        /** Where following was, every [ChordFollowCalibrator.TRACE_MS] (indexes into the tab's chords) */
        val positions: List<Int>,
    )

    /** What was heard while the player was on [name] */
    data class Chord(
        /** The chord's name as the tab shows it */
        val name: String,
        /** How many frames were heard */
        val frames: Int,
        /** Their average chroma, C = 0, as heard (so shifted by the key offset) */
        val chroma: List<Double>,
        /** The share of them, 0..1, that the default templates took for this chord or one with the same notes */
        val defaultAccuracy: Double,
        /** The same with the fitted templates */
        val fittedAccuracy: Double,
    )
}

/** Fits a [ChordFollowCalibration] to what the player played while calibrating */
object ChordFollowCalibrator {
    /** Frames quieter than this aren't counted as the player playing, whatever the calibration */
    const val QUIETEST_RMS = 0.0005

    /** At most this many chords are reported, so the upload stays small */
    const val MAX_REPORTED_CHORDS = 24

    /** The step of the position traces in a report, in ms */
    const val TRACE_MS = 500L

    /** Traces stop after this many steps (10 minutes), so the upload stays well under Firestore's document size limit */
    const val MAX_TRACE_STEPS = 1200

    /**
     * A frame is on the chord the player tapped for up to this many ms after it: they tap about 200 ms after
     * changing chord, and frames are timed at the end of their 170 ms window, 85 ms after its middle.
     */
    private const val TAP_LATENCY_MS = 115L

    /** Frames this close to a chord change, in ms, could be either chord, so they aren't used */
    private const val GUARD_MS = 250L

    /** The fewest usable frames to fit to, about ten seconds */
    private const val MIN_FRAMES = 200

    /** Template weights for the chord's third and fifth tried, relative to the root's */
    private val TONE_WEIGHTS = doubleArrayOf(0.5, 0.65, 0.8, 1.0)
    /** Template weights for notes added to the triad tried, relative to the root's */
    private val EXTENSION_WEIGHTS = doubleArrayOf(0.2, 0.35, 0.5, 0.8)
    /** Weights for the fifth above each note tried */
    private val FIFTH_WEIGHTS = doubleArrayOf(0.0, 0.1, 0.25, 0.4, 0.6)
    /** Weights for the major third above each note tried */
    private val THIRD_WEIGHTS = doubleArrayOf(0.0, 0.1, 0.2, 0.35)
    /** [ChordFollowCalibration.sharpness] values tried */
    private val SHARPNESSES = doubleArrayOf(3.0, 5.0, 8.0)

    /** How much better (a share of frames, 0..1) a fit must follow the recording than the calibration in use to be kept */
    private const val MIN_GAIN = 0.03
    /** A fit whose replay misses this share of the chord changes or more isn't kept, however its accuracy compares */
    private const val MAX_MISSED_CHANGES = 0.5

    /** The loosest [ChordFollowCalibration.maxFlatness] fitted: flatter than this is noise for anyone */
    private const val MAX_FITTED_FLATNESS = 0.6
    /** The loosest [ChordFollowCalibration.minMatch] fitted */
    private const val MIN_FITTED_MATCH = 0.2

    /** A frame the player labelled: its chroma and level, and the index in the sequence of the chord they were on */
    private class Labelled(val frame: ChromaFrame, val eventIndex: Int)

    /**
     * Fits a calibration to [recording] of the tab with [capo], comparing it with [current] (the one in use);
     * null if too little of it can be used. [sampleRate] (Hz) and [instrument] only go into the report.
     */
    fun fit(
        recording: ChordCalibrationRecording,
        capo: Int,
        current: ChordFollowCalibration,
        sampleRate: Int = 0,
        instrument: String = "",
    ): ChordFollowCalibrationResult? {
        val sequence = recording.sequence
        val distinct = sequence.distinctChords
        val chordOf = IntArray(sequence.events.size) { i -> distinct.indexOfFirst { it.name == sequence.events[i].name } }
        val matchedAs = matchedAs(distinct)
        val usable = usableFrames(recording)
        if (usable.size < MIN_FRAMES || usable.map { matchedAs[chordOf[it.eventIndex]] }.distinct().size < 2) return null

        val default = ChordFollowCalibration.DEFAULT
        val keyOffset = (0 until 12).maxBy { offset ->
            // in the order of ChordFollower.logPrior, or following would start out expecting a key calibrating didn't find
            val prior = when (offset) {
                0 -> 0.02
                ((capo % 12) + 12) % 12 -> 0.01
                else -> 0.0
            }
            classify(usable, sequence, chordOf, offset, default).accuracy + prior
        }

        val defaultScores = classify(usable, sequence, chordOf, keyOffset, default)
        var templates = default
        var bestScore = defaultScores
        for (tone in TONE_WEIGHTS) for (extension in EXTENSION_WEIGHTS) for (fifth in FIFTH_WEIGHTS) for (third in THIRD_WEIGHTS) {
            val candidate = default.copy(
                rootWeight = 1.0,
                toneWeight = tone,
                extensionWeight = extension,
                fifthAboveWeight = fifth,
                majorThirdAboveWeight = third,
            )
            val score = classify(usable, sequence, chordOf, keyOffset, candidate)
            if (score > bestScore) {
                bestScore = score
                templates = candidate
            }
        }

        val rms = usable.map { it.frame.rms }.sorted()
        val minRms = (percentile(rms, 0.1) * 0.5).coerceIn(QUIETEST_RMS, default.minRms)
        val flatness = usable.filter { it.frame.rms >= minRms }.map { it.frame.flatness }.sorted()
        val maxFlatness = (percentile(flatness, 0.9) * 1.1).coerceIn(default.maxFlatness, MAX_FITTED_FLATNESS)
        val fittedScores = classify(usable, sequence, chordOf, keyOffset, templates)
        val minMatch = (percentile(fittedScores.bestMatches.sorted(), 0.1) - 0.05).coerceIn(MIN_FITTED_MATCH, default.minMatch)
        val fitted = templates.copy(minRms = minRms, maxFlatness = maxFlatness, minMatch = minMatch)

        val labels = labels(recording)
        val calibration = SHARPNESSES.map { fitted.copy(sharpness = it) }
            .maxBy { replay(recording, labels, capo, it).accuracy }
        val fittedReplay = replay(recording, labels, capo, calibration)
        val defaultReplay = replay(recording, labels, capo, default)
        val accuracyAfter = fittedReplay.accuracy
        val accuracyDefault = defaultReplay.accuracy
        val accuracyBefore = if (current == default) accuracyDefault else replay(recording, labels, capo, current).accuracy
        val changeTimes = recording.changes.drop(1).map { it.first }.filter { it != Long.MIN_VALUE }
        val chordSeconds = changeTimes.zipWithNext { a, b -> (b - a) / 1000.0 }.sorted()

        val report = ChordFollowCalibrationReport(
            defaultsVersion = ChordFollowCalibration.DEFAULTS_VERSION,
            calibration = calibration,
            // a point or two better is chance, and a replay that misses most changes measured nothing: both of the
            // first real calibrations were kept that way, and one followed far worse than the defaults
            applied = accuracyAfter >= accuracyBefore + MIN_GAIN && fittedReplay.missedChanges < MAX_MISSED_CHANGES,
            accuracyBefore = accuracyBefore,
            accuracyDefault = accuracyDefault,
            accuracyAfter = accuracyAfter,
            capo = capo,
            keyOffset = keyOffset,
            soundSeconds = recording.soundSeconds,
            frames = usable.size,
            chordChanges = recording.chordChanges,
            rmsPercentiles = percentiles(rms),
            flatnessPercentiles = percentiles(usable.map { it.frame.flatness }.sorted()),
            bestMatchPercentiles = percentiles(defaultScores.bestMatches.sorted()),
            playedMatchPercentiles = percentiles(defaultScores.playedMatches.sorted()),
            chords = usable.groupBy { chordOf[it.eventIndex] }.entries
                .sortedByDescending { it.value.size }
                .take(MAX_REPORTED_CHORDS)
                .map { (d, frames) ->
                    ChordFollowCalibrationReport.Chord(
                        name = distinct[d].name,
                        frames = frames.size,
                        chroma = List(12) { pc -> round3(frames.sumOf { it.frame.chroma[pc] } / frames.size) },
                        defaultAccuracy = round3(defaultScores.correctByChord[d] / frames.size.toDouble()),
                        fittedAccuracy = round3(fittedScores.correctByChord[d] / frames.size.toDouble()),
                    )
                },
            defaultReplay = defaultReplay,
            fittedReplay = fittedReplay,
            tappedPositions = tappedTrace(recording),
            chordSecondsPercentiles = percentiles(chordSeconds),
            tabChords = sequence.events.size,
            distinctChords = distinct.size,
            sampleRate = sampleRate,
            instrument = instrument,
            pitchRange = pitchRange(usable),
            tab = recording.tab,
        )
        return ChordFollowCalibrationResult(calibration, keyOffset, accuracyBefore, accuracyDefault, accuracyAfter, report)
    }

    /** For each frame of [recording], the index of the chord the player was on, or -1 if it's too close to a change to tell */
    internal fun labels(recording: ChordCalibrationRecording): IntArray {
        val changes = recording.changes
        var c = 0
        return IntArray(recording.frames.size) { f ->
            val heardMs = recording.frames[f].second + TAP_LATENCY_MS
            while (c + 1 < changes.size && changes[c + 1].first <= heardMs) c++
            // compared this way round, as a move before any audio is at Long.MIN_VALUE, which can't be subtracted
            val nearPrevious = c > 0 && changes[c].first > heardMs - GUARD_MS
            val nearNext = c + 1 < changes.size && changes[c + 1].first - heardMs < GUARD_MS
            if (nearPrevious || nearNext) -1 else changes[c].second
        }
    }

    /** The frames that are sound (not silence) and clearly on one chord */
    private fun usableFrames(recording: ChordCalibrationRecording): List<Labelled> {
        val labels = labels(recording)
        return recording.frames.indices
            .filter { labels[it] >= 0 && !recording.frames[it].first.isSilent && recording.frames[it].first.rms >= QUIETEST_RMS }
            .map { Labelled(recording.frames[it].first, labels[it]) }
    }

    /**
     * For each of [distinct], the index of the first chord with its notes, which it's matched as. As in [ChordFollower], that includes
     * D and D/F#: only the lowest note tells them apart when following, so templates shouldn't be chosen for doing it.
     */
    private fun matchedAs(distinct: List<ChordEvent>): IntArray =
        IntArray(distinct.size) { d -> distinct.indexOfFirst { it.pitchClasses == distinct[d].pitchClasses } }

    /** How chord templates fared on frames one at a time; compared by [accuracy], then by [meanMargin] */
    private class Scores(
        /** The share of frames whose likeliest chord in the song was the one played, or one with the same notes */
        val accuracy: Double,
        /** The played chord's match minus the best of the chords with other notes, averaged over the frames */
        val meanMargin: Double,
        /** Each frame's best match with any of the song's chords */
        val bestMatches: List<Double>,
        /** Each frame's match with the chord played */
        val playedMatches: List<Double>,
        /** For each distinct chord (by name), how many of its frames it, or one with the same notes, was the likeliest for */
        val correctByChord: IntArray,
    ) {
        /** Whether these templates did better than [other]'s */
        operator fun compareTo(other: Scores): Int =
            if (accuracy != other.accuracy) accuracy.compareTo(other.accuracy) else meanMargin.compareTo(other.meanMargin)
    }

    /** How well [calibration]'s templates, shifted by [offset], tell each frame's chord from the song's others */
    private fun classify(frames: List<Labelled>, sequence: ChordSequence, chordOf: IntArray, offset: Int, calibration: ChordFollowCalibration): Scores {
        val distinct = sequence.distinctChords
        val matchedAs = matchedAs(distinct)
        val matched = matchedAs.distinct()
        val templates = distinct.map { ChordTemplate.of(it.pitchClasses, it.root, it.bass, offset, calibration) }
        val correctByChord = IntArray(distinct.size)
        val bestMatches = ArrayList<Double>(frames.size)
        val playedMatches = ArrayList<Double>(frames.size)
        var correct = 0
        var margin = 0.0
        for (labelled in frames) {
            val name = chordOf[labelled.eventIndex]
            val played = matchedAs[name]
            var bestOther = Double.NEGATIVE_INFINITY
            var playedScore = 0.0
            for (d in matched) {
                val score = ChordTemplate.match(labelled.frame.chroma, templates[d])
                if (d == played) playedScore = score else if (score > bestOther) bestOther = score
            }
            if (playedScore > bestOther) {
                correct++
                correctByChord[name]++
            }
            margin += playedScore - bestOther
            bestMatches.add(maxOf(playedScore, bestOther))
            playedMatches.add(playedScore)
        }
        return Scores(correct.toDouble() / frames.size, margin / frames.size, bestMatches, playedMatches, correctByChord)
    }

    /**
     * Follows [recording] with [calibration] as the app would (searching for the key) and reports how it went. A frame
     * counts as right when following is on the chord the player was on, anywhere in a run of it written several times.
     */
    internal fun replay(
        recording: ChordCalibrationRecording,
        labels: IntArray,
        capo: Int,
        calibration: ChordFollowCalibration,
    ): ChordFollowCalibrationReport.Replay {
        val events = recording.sequence.events
        val changes = recording.changes
        val follower = ChordFollower(recording.sequence, capo, changes.first().second, calibration)
        val uses = IntArray(FrameUse.entries.size)
        var sound = 0
        var counted = 0
        var right = 0
        var soundSeconds = 0.0
        var keyFoundSeconds: Double? = null
        val positions = mutableListOf<Int>()
        var nextTraceMs = recording.frames.firstOrNull()?.second ?: 0L
        // chord changes after the start: when the chord really changed, and whether following has reached it yet
        var change = 0
        var reached = true
        val landings = mutableListOf<Double>()
        var missed = 0
        var lastMs: Long? = null
        // the player taps once for a chord written several times in a row, so anywhere in that run counts
        val runStart = IntArray(events.size)
        for (i in 1 until events.size) runStart[i] = if (events[i].name == events[i - 1].name) runStart[i - 1] else i
        fun onChord(at: Int, target: Int) = runStart[at] == runStart[target]

        for ((f, frameAndTime) in recording.frames.withIndex()) {
            val (frame, timeMs) = frameAndTime
            val state = follower.process(frame, timeMs)
            val isSound = !frame.isSilent && frame.rms >= QUIETEST_RMS
            if (isSound) {
                sound++
                uses[follower.lastFrameUse.ordinal]++
                soundSeconds += lastMs?.let { (timeMs - it).coerceIn(0, 500) / 1000.0 } ?: 0.0
                if (keyFoundSeconds == null && state.keyOffset != null) keyFoundSeconds = soundSeconds
            }
            lastMs = timeMs

            while (change + 1 < changes.size && changedAtMs(changes[change + 1].first) <= timeMs) {
                change++
                if (!reached) missed++
                reached = false
                // A move that isn't Next is the player putting the position right (a repeat, say), as they would while
                // following; without it, following can't go back and the replay measures nothing
                val target = changes[change].second
                if (target != recording.nextDifferentChord(changes[change - 1].second)) {
                    follower.seek(target)
                    // the player moved it there, so it's not a change following had to find
                    reached = true
                }
            }
            if (!reached && change > 0 && onChord(state.eventIndex, changes[change].second)) {
                reached = true
                landings.add((timeMs - changedAtMs(changes[change].first)).coerceIn(0, Long.MAX_VALUE / 2) / 1000.0)
            }

            if (timeMs >= nextTraceMs && positions.size < MAX_TRACE_STEPS) {
                positions.add(state.eventIndex)
                nextTraceMs += TRACE_MS
            }

            val label = labels[f]
            if (label < 0 || !isSound) continue
            counted++
            if (onChord(state.eventIndex, label)) right++
        }
        if (!reached && change > 0) missed++
        val changeCount = changes.size - 1
        val sortedLandings = landings.sorted()
        return ChordFollowCalibrationReport.Replay(
            accuracy = if (counted == 0) 0.0 else right.toDouble() / counted,
            droppedSilent = share(uses[FrameUse.Silent.ordinal], sound),
            droppedNoise = share(uses[FrameUse.Noise.ordinal], sound),
            droppedNoMatch = share(uses[FrameUse.NoMatch.ordinal], sound),
            keyFoundSeconds = keyFoundSeconds?.let(::round3),
            landingSecondsPercentiles = listOf(0.5, 0.9).map { round3(percentile(sortedLandings, it)) },
            missedChanges = share(missed, changeCount),
            positions = positions,
        )
    }

    /** What range [frames] were in */
    private fun pitchRange(frames: List<Labelled>): ChordFollowCalibrationReport.PitchRange =
        PitchRangeAccumulator().apply { frames.forEach { add(it.frame) } }.result()

    /** [value] rounded to one decimal place */
    internal fun round1(value: Double): Double = (value * 10).roundToInt() / 10.0

    /** The chord the player said they were on, every [TRACE_MS] of [recording], as in [ChordFollowCalibrationReport.tappedPositions] */
    private fun tappedTrace(recording: ChordCalibrationRecording): List<Int> {
        val changes = recording.changes
        val trace = mutableListOf<Int>()
        var nextTraceMs = recording.frames.firstOrNull()?.second ?: return trace
        var c = 0
        for ((_, timeMs) in recording.frames) {
            if (timeMs < nextTraceMs || trace.size >= MAX_TRACE_STEPS) continue
            while (c + 1 < changes.size && changedAtMs(changes[c + 1].first) <= timeMs) c++
            trace.add(changes[c].second)
            nextTraceMs += TRACE_MS
        }
        return trace
    }

    /** When the chord really changed, for a move the player tapped at [tappedMs]; a tap before any audio stays at the start */
    private fun changedAtMs(tappedMs: Long): Long = if (tappedMs == Long.MIN_VALUE) tappedMs else tappedMs - TAP_LATENCY_MS

    /** [count] out of [total], rounded to three decimal places; 0 when there's no total */
    internal fun share(count: Int, total: Int): Double = if (total == 0) 0.0 else round3(count.toDouble() / total)

    /** The 10th, 50th and 90th percentiles of [sorted], to three decimal places */
    internal fun percentiles(sorted: List<Double>): List<Double> = listOf(0.1, 0.5, 0.9).map { round3(percentile(sorted, it)) }

    /** The [fraction] percentile of [sorted] (nearest rank); 0 if it's empty */
    internal fun percentile(sorted: List<Double>, fraction: Double): Double =
        if (sorted.isEmpty()) 0.0 else sorted[((sorted.size - 1) * fraction).roundToInt()]

    /** [value] rounded to three decimal places, so uploads stay small */
    internal fun round3(value: Double): Double = (value * 1000).roundToInt() / 1000.0
}

/** Adds up what range sound frames were in, for a [ChordFollowCalibrationReport.PitchRange] */
internal class PitchRangeAccumulator {
    /** The sum of the frames' [ChromaFrame.octaveEnergy] */
    private val octaveEnergy = DoubleArray(ChromaExtractor.OCTAVE_BANDS)
    /** How many frames were added */
    private var frames = 0
    /** Each frame's lowest strong note, in Hz, where it had one */
    private val lowestHz = mutableListOf<Double>()
    /** Each frame's highest strong note, in Hz, where it had one */
    private val highestHz = mutableListOf<Double>()

    /** Counts [frame], which should be sound rather than silence */
    fun add(frame: ChromaFrame) {
        frames++
        for (b in octaveEnergy.indices) octaveEnergy[b] += frame.octaveEnergy[b]
        if (frame.lowestHz > 0) lowestHz.add(frame.lowestHz)
        if (frame.highestHz > 0) highestHz.add(frame.highestHz)
    }

    /** The range of the frames added; all zeros if there were none */
    fun result(): ChordFollowCalibrationReport.PitchRange = ChordFollowCalibrationReport.PitchRange(
        octaveEnergy = List(octaveEnergy.size) { b -> if (frames == 0) 0.0 else ChordFollowCalibrator.round3(octaveEnergy[b] / frames) },
        lowestHzPercentiles = ChordFollowCalibrator.percentiles(lowestHz.sorted()).map(ChordFollowCalibrator::round1),
        highestHzPercentiles = ChordFollowCalibrator.percentiles(highestHz.sorted()).map(ChordFollowCalibrator::round1),
    )
}
