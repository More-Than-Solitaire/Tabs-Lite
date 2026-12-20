package com.gbros.tabslite.audio

import com.gbros.tabslite.data.chord.ChordSequence
import kotlin.math.abs
import kotlin.math.exp
import kotlin.math.ln

/** What [ChordFollower.process] did with a frame */
enum class FrameUse {
    /** Quieter than the calibration's quietest sound, so ignored */
    Silent,

    /** Too flat a spectrum to be notes */
    Noise,

    /** Nothing in the song matched it well enough */
    NoMatch,

    /** Weighed in working out the position */
    Used,
}

/** How the player told [ChordFollower.seek] where they are */
enum class SeekPrecision {
    /** They tapped the chord: it's that one, so what's heard next also shows which key they're in */
    Exact,

    /** They tapped near a chord (on its line): it's that one or one beside it, which still shows the key */
    Near,

    /** They scrolled it to the reading line, only roughly where they are, so it says nothing about the key */
    Scrolled,
}

/** How sure chord following is of where the player is */
enum class ChordFollowStatus {
    /** Still working out which key the player is in (capo or tuning), or nothing heard yet; the position still moves */
    Listening,

    Following,

    /** The position is held until what's played matches the current chord again */
    Lost,
}

/**
 * [confidence] is from 0 to 1; [keyOffset] is semitones between the chords as shown and as played,
 * or null while still working it out.
 */
data class ChordFollowState(
    /** The index in [ChordSequence.events] of the chord being played */
    val eventIndex: Int,
    /** How likely that position is */
    val confidence: Double,
    /** How sure it is of the position */
    val status: ChordFollowStatus,
    /** The key offset worked out, or null while still working it out */
    val keyOffset: Int?,
    /** Whether, over the last half minute or so of playing, it mostly couldn't tell where the player was */
    val struggling: Boolean = false,
)

/**
 * Tracks the position under all 12 key offsets at once, so a capo that moves is found again. How long each chord
 * usually lasts is learned as the player goes, which is what moves it through repeated chords that sound the same.
 * It never reads the clock, so tests can run it at any speed.
 */
class ChordFollower(
    /** The chords to follow; must not be empty */
    private val sequence: ChordSequence,
    /** The tab's capo fret, the most likely key offset */
    private val capo: Int = 0,
    startIndex: Int = 0,
    /** How to read the audio: the defaults, or fitted to the player */
    private val calibration: ChordFollowCalibration = ChordFollowCalibration.DEFAULT,
    /** The key offset, if it's already known (from calibrating on this tab), so it isn't searched for; 0..11 */
    knownKeyOffset: Int? = null,
) {
    /** [sequence]'s chords, in order */
    private val events = sequence.events
    /** How many chords [events] has */
    private val n = events.size

    init {
        require(n > 0) { "Nothing to follow" }
    }

    /** Each chord in [sequence] once, by name */
    private val distinct = sequence.distinctChords
    /** For each event, its index in [distinct] */
    private val chordOf = IntArray(n) { i -> distinct.indexOfFirst { it.name == events[i].name } }

    /** templates[offset][distinct chord] */
    private val templates = Array(12) { offset ->
        Array(distinct.size) { d -> ChordTemplate.of(distinct[d].pitchClasses, distinct[d].root, distinct[d].bass, offset, calibration) }
    }

    /** For each position, the section starts at least two chords before it (places to jump back to) */
    private val backTargets: Array<IntArray> = Array(n) { i -> sequence.sectionStarts.filter { it < i - 1 }.toIntArray() }

    /** For each position, where the second chord change after it is (or the last chord) */
    private val twoChangesAhead = IntArray(n) { i -> nextChange(nextChange(i)) }

    /** For each position, the last chord at most [MAX_LINES_AHEAD] lines below its own */
    private val lineCap = IntArray(n).also { cap ->
        var j = 0
        for (i in 0 until n) {
            if (j < i) j = i
            while (j + 1 < n && events[j + 1].line <= events[i].line + MAX_LINES_AHEAD) j++
            cap[i] = j
        }
    }

    /** The first chord after [index] with a different name, or the last chord if there's none */
    private fun nextChange(index: Int): Int =
        (index + 1 until n).firstOrNull { events[it].name != events[index].name } ?: (n - 1)

    /** The chord the player last put the position on; following never moves before it (ANDROID-7A) */
    private var floor = startIndex.coerceIn(0, n - 1)

    /**
     * The last chord on the player's screen, or null if unknown. The position never moves past it (or past
     * [MAX_LINES_AHEAD] lines) except to the next two chords, since the player plays what they can see (ANDROID-76).
     */
    var lastVisibleEventIndex: Int? = null

    /** For each key offset, the probability of each position */
    private val beliefs = Array(12) { DoubleArray(n) }
    /** Working space for [step] */
    private val scratch = DoubleArray(n)
    /** While no key is chosen, the probability of each position over all keys, weighted by how likely each key is */
    private val mixture = DoubleArray(n)
    /**
     * For each key offset, the log likelihood of what's been heard, fading over [EVIDENCE_SECONDS] of sound: without
     * fading, the key followed for minutes could never be overtaken when the capo moves
     */
    private val evidence = DoubleArray(12)
    /** For each key offset and [distinct] chord, how well the latest frame matches it, from -1 to 1 */
    private val scores = Array(12) { DoubleArray(distinct.size) }
    /** For each key offset, its best score in [scores] */
    private val bestScores = DoubleArray(12)
    /** The key offset found by calibrating on this tab, 0..11, or null */
    private val knownOffset: Int? = knownKeyOffset?.let { ((it % 12) + 12) % 12 }
    /** The key offset being followed, or null while still working it out */
    private var chosenOffset: Int? = knownOffset
    /** Seconds of audio heard while working out the first key offset */
    private var searchSeconds = 0.0
    /** A key offset that explains the audio clearly better than [chosenOffset], or null */
    private var challenger: Int? = null
    /** Seconds of sound [challenger] has stayed clearly better for */
    private var challengerSeconds = 0.0

    /** The position reported */
    private var committed = startIndex.coerceIn(0, n - 1)
    /** A likelier position than [committed] that hasn't stayed likeliest long enough to move to, or null */
    private var candidate: Int? = null
    /** When [candidate] became the candidate */
    private var candidateSinceMs = 0L
    /** When the previous frame was heard, or null before the first */
    private var lastTimeMs: Long? = null

    /** Learned average seconds per chord */
    var secondsPerChord: Double = DEFAULT_SECONDS_PER_CHORD
        private set
    /** When [commit] last moved the position, or null since the start or a [seek] */
    private var lastCommitMs: Long? = null
    /** Whether [commit] last moved the position forward to a chord with a different name */
    private var lastCommitWasChange = false

    /** The committed chord's match minus the best match, smoothed over time; never above 0 */
    private var agreement = 0.0

    /** The spectral flux's smoothed mean, for spotting onsets */
    private var fluxMean = 0.0
    /** The spectral flux's smoothed mean distance from [fluxMean] */
    private var fluxDeviation = 0.0
    /** When the last onset was detected, or null before the first */
    private var lastOnsetMs: Long? = null
    /** The times of recent onsets, trimmed to the last [ONSET_RATE_WINDOW_MS] */
    private val recentOnsets = ArrayDeque<Long>()

    /** Seconds of sound heard, decaying with [STRUGGLE_WINDOW_SECONDS] */
    private var heardSeconds = 0.0
    /** Of [heardSeconds], those it couldn't place: noise, nothing like the song's chords, or not following */
    private var unplacedSeconds = 0.0
    /** Seconds of sound heard since the start, not decayed */
    private var totalHeardSeconds = 0.0

    /** The latest position and status */
    var state: ChordFollowState = ChordFollowState(
        committed,
        1.0,
        if (chosenOffset == null) ChordFollowStatus.Listening else ChordFollowStatus.Following,
        chosenOffset,
    )
        private set

    init {
        seed(committed..committed, committed)
    }

    /**
     * Moves the position to [eventIndex], restarting the belief there (spread over the chords beside it unless
     * [precision] is exact). After a tap, the key is worked out again from what's heard next.
     */
    fun seek(eventIndex: Int, precision: SeekPrecision = SeekPrecision.Exact) {
        committed = eventIndex.coerceIn(0, n - 1)
        val around = when (precision) {
            SeekPrecision.Exact -> committed..committed
            SeekPrecision.Near -> around(committed, NEAR_CHORDS)
            SeekPrecision.Scrolled -> around(committed, SCROLLED_CHORDS)
        }
        floor = around.first
        candidate = null
        lastCommitWasChange = false
        lastCommitMs = null
        agreement = 0.0
        seed(around, committed)
        // What was heard before may have been matched to the wrong chords, which is why the player put it right; a scroll
        // is too rough a position to judge keys by, and could switch to a wrong one
        if (precision != SeekPrecision.Scrolled) {
            evidence.fill(0.0)
            challenger = null
        }
        state = state.copy(eventIndex = committed, confidence = 1.0)
    }

    /** The chords at most [chords] either side of [center] and at most a line from it */
    private fun around(center: Int, chords: Int): IntRange {
        val line = events[center].line
        var first = center
        while (first > 0 && center - first < chords && abs(events[first - 1].line - line) <= 1) first--
        var last = center
        while (last < n - 1 && last - center < chords && abs(events[last + 1].line - line) <= 1) last++
        return first..last
    }

    /** What the last call to [process] did with its frame, for measuring how well the calibration suits the player */
    var lastFrameUse: FrameUse = FrameUse.Silent
        private set

    /** [timeMs] is when the block was heard, from any fixed starting point. */
    fun process(frame: ChromaFrame, timeMs: Long): ChordFollowState {
        val dt = (lastTimeMs?.let { (timeMs - it) / 1000.0 } ?: DEFAULT_FRAME_SECONDS).coerceIn(0.0, MAX_FRAME_SECONDS)
        lastTimeMs = timeMs

        // hold the position through silence and noise
        lastFrameUse = FrameUse.Silent
        if (frame.isSilent || frame.rms < calibration.minRms) return state
        lastFrameUse = FrameUse.Noise
        val decay = exp(-dt / STRUGGLE_WINDOW_SECONDS)
        heardSeconds = heardSeconds * decay + dt
        unplacedSeconds *= decay
        totalHeardSeconds += dt
        if (frame.flatness > calibration.maxFlatness) return unplaced(dt)

        var best = Double.NEGATIVE_INFINITY
        for (offset in 0 until 12) {
            var offsetBest = Double.NEGATIVE_INFINITY
            for (d in distinct.indices) {
                val score = ChordTemplate.match(frame.chroma, templates[offset][d])
                scores[offset][d] = score
                if (score > offsetBest) offsetBest = score
            }
            bestScores[offset] = offsetBest
            if (offsetBest > best) best = offsetBest
        }
        // nothing in the song sounds like this in any key: someone talking, or noodling between songs
        if (best < calibration.minMatch) {
            lastFrameUse = FrameUse.NoMatch
            return unplaced(dt)
        }

        val onset = detectOnset(frame.flux, timeMs)
        val advance = advanceProbability(dt, onset, timeMs)
        val fade = exp(-dt / EVIDENCE_SECONDS)
        for (offset in 0 until 12) {
            evidence[offset] *= fade
            // A key the frame sounds like nothing in loses about as much evidence as stepping would have cost it
            evidence[offset] += if (bestScores[offset] >= calibration.minMatch) {
                step(beliefs[offset], scores[offset], best, advance)
            } else {
                calibration.sharpness * (bestScores[offset] - best)
            }
        }
        // ...and learns nothing about the position, so it takes the followed key's. Left where it was, it stayed on the
        // first chord for a whole verse and, when the capo moved, had the player start the song again.
        val followed = chosenOffset?.takeIf { bestScores[it] >= calibration.minMatch }
        if (followed != null) {
            for (offset in 0 until 12) {
                if (bestScores[offset] < calibration.minMatch) beliefs[followed].copyInto(beliefs[offset])
            }
        }
        // Each frame is worth a few points, so minutes of one key would take as long to overcome when the capo moves
        val leader = evidence.max()
        for (offset in 0 until 12) evidence[offset] = maxOf(evidence[offset], leader - MAX_EVIDENCE_GAP)
        chooseOffset(dt)

        val chosen = chosenOffset
        if (bestScores[chosen ?: likeliestOffset()] < calibration.minMatch) {
            lastFrameUse = FrameUse.NoMatch
            if (chosen == null) state = state.copy(status = ChordFollowStatus.Listening, keyOffset = null)
            return unplaced(dt)
        }
        lastFrameUse = FrameUse.Used

        // Until a key is chosen, the position comes from every key, each as likely as it explains the audio, so it
        // moves from the first chord change rather than once the key is known
        val belief = if (chosen != null) beliefs[chosen] else mix()
        updateCommitted(belief, timeMs)
        if (chosen == null) {
            state = ChordFollowState(committed, belief[committed], ChordFollowStatus.Listening, null, state.struggling)
            return unplaced(dt)
        }
        updateStatus(scores[chosen], dt)
        state = ChordFollowState(committed, belief[committed], state.status, chosen, state.struggling)
        return if (state.status == ChordFollowStatus.Following) withStruggling() else unplaced(dt)
    }

    /** How likely each key offset is, as a log: its faded evidence plus its prior */
    private fun keyScore(offset: Int): Double = evidence[offset] + logPrior(offset)

    /** The key offset that best explains the audio so far */
    private fun likeliestOffset(): Int = (0 until 12).maxBy(::keyScore)

    /** [mixture], filled with every key's belief weighted by how likely that key is */
    private fun mix(): DoubleArray {
        val top = keyScore(likeliestOffset())
        var total = 0.0
        mixture.fill(0.0)
        for (offset in 0 until 12) {
            val weight = exp(keyScore(offset) - top)
            total += weight
            if (weight < MIN_MIX_WEIGHT) continue
            val belief = beliefs[offset]
            for (i in 0 until n) mixture[i] += weight * belief[i]
        }
        for (i in 0 until n) mixture[i] /= total
        return mixture
    }

    /** Counts [dt] seconds of sound it couldn't place, and returns the state */
    private fun unplaced(dt: Double): ChordFollowState {
        unplacedSeconds += dt
        return withStruggling()
    }

    /** [state] with [ChordFollowState.struggling] brought up to date */
    private fun withStruggling(): ChordFollowState {
        val struggling = totalHeardSeconds >= MIN_STRUGGLE_SECONDS && unplacedSeconds >= heardSeconds * STRUGGLE_SHARE
        if (struggling != state.struggling) state = state.copy(struggling = struggling)
        return state
    }

    /** The last chord the position may move to now: the next two chords, else the screen within [MAX_LINES_AHEAD] lines */
    private fun reach(): Int {
        val shown = lastVisibleEventIndex?.let { minOf(it, lineCap[committed]) } ?: lineCap[committed]
        return maxOf(twoChangesAhead[committed], shown, committed)
    }

    /** How much of the recovery chance position [i] gets, relative to the others: most just ahead of [committed] */
    private fun recoveryWeight(i: Int): Double =
        if (i >= committed) 1.0 / (1 + i - committed) else BEHIND_RECOVERY_SHARE / (1 + committed - i)

    /** Returns the log of the normalizer: how well this offset explains the frame */
    private fun step(belief: DoubleArray, chordScores: DoubleArray, best: Double, advance: Double): Double {
        scratch.fill(0.0)
        for (i in 0 until n) {
            val mass = belief[i]
            if (mass < 1e-15) continue
            val forward = minOf(n - 1 - i, SKIP_WEIGHTS.size)
            val back = backTargets[i]
            val backCount = back.count { it >= floor }
            // Until the player is on it, the last chord is left at the same rate as the others, or in a song
            // that starts and ends on the same chord the position would slowly move to the last.
            val moveAway = if (forward > 0 || i != committed) advance else 0.0
            val jumpBack = if (backCount > 0) advance * BACK_JUMP_SHARE else 0.0
            scratch[i] += mass * (1 - moveAway - jumpBack)
            if (forward > 0) {
                var total = 0.0
                for (s in 0 until forward) total += SKIP_WEIGHTS[s]
                for (s in 0 until forward) scratch[i + 1 + s] += mass * moveAway * SKIP_WEIGHTS[s] / total
            }
            for (target in back) if (target >= floor) scratch[target] += mass * jumpBack / backCount
        }

        // Recovery only reaches positions near the player, mostly just ahead: spread over the whole song,
        // it let a matching verse far ahead win, and the screen jumped off the page (ANDROID-76, 79).
        val reach = reach()
        var recoveryTotal = 0.0
        for (i in floor..reach) recoveryTotal += recoveryWeight(i)
        var sum = 0.0
        for (i in 0 until n) {
            if (i < floor || i > reach) {
                belief[i] = 0.0
                continue
            }
            val prior = (1 - RECOVERY) * scratch[i] + RECOVERY * recoveryWeight(i) / recoveryTotal
            val value = prior * exp(calibration.sharpness * (chordScores[chordOf[i]] - best))
            belief[i] = value
            sum += value
        }
        for (i in 0 until n) belief[i] /= sum
        return ln(sum)
    }

    /**
     * When the player is strumming, chords change on strums, so the chance is concentrated on onset
     * frames; the average rate still matches [secondsPerChord].
     */
    private fun advanceProbability(dt: Double, onset: Boolean, timeMs: Long): Double {
        while (recentOnsets.isNotEmpty() && timeMs - recentOnsets.first() > ONSET_RATE_WINDOW_MS) recentOnsets.removeFirst()
        val onsetsPerSecond = recentOnsets.size * 1000.0 / ONSET_RATE_WINDOW_MS
        val probability = if (onsetsPerSecond >= MIN_STRUM_RATE) {
            if (onset) 1 - exp(-1 / (secondsPerChord * onsetsPerSecond)) else (1 - exp(-dt / secondsPerChord)) * BETWEEN_STRUMS_SHARE
        } else {
            1 - exp(-dt / secondsPerChord)
        }
        return probability.coerceAtMost(MAX_ADVANCE)
    }

    /** Whether this frame's [flux] is an onset, well above its recent level; also updates that level */
    private fun detectOnset(flux: Double, timeMs: Long): Boolean {
        val threshold = fluxMean + ONSET_DEVIATIONS * fluxDeviation
        val onset = flux > threshold && flux > MIN_ONSET_FLUX &&
            (lastOnsetMs?.let { timeMs - it >= ONSET_REFRACTORY_MS } ?: true)
        fluxDeviation += FLUX_SMOOTHING * (abs(flux - fluxMean) - fluxDeviation)
        fluxMean += FLUX_SMOOTHING * (flux - fluxMean)
        if (onset) {
            lastOnsetMs = timeMs
            recentOnsets.addLast(timeMs)
        }
        return onset
    }

    /**
     * Chooses the first key offset once one clearly explains the audio better than the rest (or after
     * [MAX_SEARCH_SECONDS]), and switches to another once it has explained it clearly better for [SWITCH_SECONDS].
     */
    private fun chooseOffset(dt: Double) {
        val chosen = chosenOffset
        if (chosen == null) {
            searchSeconds += dt
            if (searchSeconds < MIN_SEARCH_SECONDS) return
            val ranked = (0 until 12).sortedByDescending(::keyScore)
            val margin = keyScore(ranked[0]) - keyScore(ranked[1])
            if (margin < LOCK_MARGIN && searchSeconds < MAX_SEARCH_SECONDS) return
            choose(ranked[0])
            return
        }
        val ranked = (0 until 12).sortedByDescending(::keyScore)
        val likeliest = ranked[0]
        // A held chord fits several keys about as well (D is C with a capo on 2, or F on 9), so it must beat them all
        if (likeliest == chosen || keyScore(likeliest) - keyScore(chosen) < SWITCH_MARGIN ||
            keyScore(likeliest) - keyScore(ranked[1]) < LOCK_MARGIN
        ) {
            challenger = null
            return
        }
        if (likeliest != challenger) {
            challenger = likeliest
            challengerSeconds = 0.0
        }
        challengerSeconds += dt
        if (challengerSeconds >= SWITCH_SECONDS) choose(likeliest)
    }

    /** Follows key [offset] from now on */
    private fun choose(offset: Int) {
        chosenOffset = offset
        challenger = null
        candidate = null
        agreement = 0.0
        state = state.copy(status = ChordFollowStatus.Following, keyOffset = offset)
    }

    /** The log prior of a key offset: highest for the one calibrating found, then the capo's, then none, then the rest */
    private fun logPrior(offset: Int): Double {
        val prior = when (offset) {
            ((capo % 12) + 12) % 12 -> 0.0
            0 -> -1.0
            else -> -3.0
        }
        return if (knownOffset == null || offset == knownOffset) prior else prior - KNOWN_KEY_PRIOR
    }

    /** Moves [committed] to the likeliest position once it has been likely enough for long enough */
    private fun updateCommitted(belief: DoubleArray, timeMs: Long) {
        val likeliest = belief.indices.maxBy { belief[it] }
        if (likeliest == committed) {
            candidate = null
            return
        }
        val nearForward = likeliest - committed in 1..SKIP_WEIGHTS.size + 1
        // going back is rare (a repeat), and a wrong move back loses the player's place (ANDROID-7A)
        val threshold = when {
            nearForward -> COMMIT_PROBABILITY
            likeliest < committed -> BACK_PROBABILITY
            else -> JUMP_PROBABILITY
        }
        if (belief[likeliest] < threshold) {
            candidate = null
            return
        }
        if (likeliest != candidate) {
            candidate = likeliest
            candidateSinceMs = timeMs
        }
        val hold = if (nearForward) FORWARD_HOLD_MS else JUMP_HOLD_MS
        if (timeMs - candidateSinceMs >= hold) commit(likeliest, timeMs)
    }

    /** Moves the position to [index], learning [secondsPerChord] from clear chord changes */
    private fun commit(index: Int, timeMs: Long) {
        val steps = index - committed
        val isChange = steps > 0 && events[index].name != events[committed].name
        val lastMs = lastCommitMs
        // learn the tempo from clear chord changes only; moving on through a repeated chord is a
        // guess based on the tempo, so learning from it would feed the guess back into itself
        if (isChange && lastCommitWasChange && lastMs != null && steps <= SKIP_WEIGHTS.size + 1) {
            val sample = (timeMs - lastMs) / 1000.0 / steps
            if (sample in MIN_SECONDS_PER_CHORD..MAX_SECONDS_PER_CHORD) {
                secondsPerChord = (secondsPerChord + TEMPO_SMOOTHING * (sample - secondsPerChord))
                    .coerceIn(MIN_SECONDS_PER_CHORD, MAX_SECONDS_PER_CHORD)
            }
        }
        lastCommitWasChange = isChange
        lastCommitMs = timeMs
        committed = index
        candidate = null
    }

    /** Sets the status from [agreement] */
    private fun updateStatus(chordScores: DoubleArray, dt: Double) {
        val difference = chordScores[chordOf[committed]] - chordScores.max()
        agreement += (1 - exp(-dt / AGREEMENT_SECONDS)) * (difference - agreement)
        val lost = agreement < LOST_AGREEMENT
        state = state.copy(status = if (lost) ChordFollowStatus.Lost else ChordFollowStatus.Following)
    }

    /** Puts nearly all of every offset's belief on [around], most on [center] and less the further from it */
    private fun seed(around: IntRange, center: Int) {
        var total = 0.0
        for (i in around) total += 1.0 / (1 + abs(i - center))
        for (offset in 0 until 12) {
            val belief = beliefs[offset]
            belief.fill(RECOVERY / n)
            for (i in around) belief[i] += (1 - RECOVERY) / (1 + abs(i - center)) / total
        }
    }

    companion object {
        /** The time constant, in seconds of sound, over which struggling is judged */
        private const val STRUGGLE_WINDOW_SECONDS = 30.0
        /** It can't be struggling before hearing this many seconds of sound */
        private const val MIN_STRUGGLE_SECONDS = 20.0
        /** The share of recent sound it couldn't place from which it's struggling */
        private const val STRUGGLE_SHARE = 0.6

        /** Relative chance of moving on by 1, 2 or 3 chords */
        private val SKIP_WEIGHTS = doubleArrayOf(0.85, 0.12, 0.03)

        /** The chance of jumping back to a section start, as a share of the chance of moving on */
        private const val BACK_JUMP_SHARE = 0.01

        /** How many lines of the tab ahead of the chord being played the position can move to, on a large screen */
        private const val MAX_LINES_AHEAD = 4

        /** The recovery weight of positions behind the chord being played, relative to those ahead */
        private const val BEHIND_RECOVERY_SHARE = 0.1

        /** Spread over the positions it may move to, mostly just ahead, so it can recover from a missed chord */
        private const val RECOVERY = 1e-4

        /** The most the chance of moving on can be in one frame */
        private const val MAX_ADVANCE = 0.6
        /** [secondsPerChord] before any is learned */
        private const val DEFAULT_SECONDS_PER_CHORD = 2.0
        /** The least [secondsPerChord] is learned as */
        private const val MIN_SECONDS_PER_CHORD = 0.4
        /** The most [secondsPerChord] is learned as */
        private const val MAX_SECONDS_PER_CHORD = 8.0
        /** How far each measured chord length moves [secondsPerChord], from 0 to 1 */
        private const val TEMPO_SMOOTHING = 0.3
        /** [ChordFollowListener]'s hop of 2048 samples at 48 kHz */
        private const val DEFAULT_FRAME_SECONDS = 0.043
        /** The longest time between frames counted, in seconds */
        private const val MAX_FRAME_SECONDS = 0.5

        /** How likely a position a few chords ahead must be to move to it */
        private const val COMMIT_PROBABILITY = 0.5
        /** How likely any other position ahead must be to move to it */
        private const val JUMP_PROBABILITY = 0.6
        /** How likely a position behind must be to move back to it */
        private const val BACK_PROBABILITY = 0.8
        /** How long a position a few chords ahead must stay the likeliest before moving to it */
        private const val FORWARD_HOLD_MS = 120L
        /** How long any other position must stay the likeliest before moving to it */
        private const val JUMP_HOLD_MS = 1000L

        /** The least audio, in seconds, heard before a key offset is picked */
        private const val MIN_SEARCH_SECONDS = 2.5
        /** After this many seconds of audio the likeliest key offset is picked, however close the next one is */
        private const val MAX_SEARCH_SECONDS = 10.0
        /** How much higher the best key offset's log likelihood plus prior must be than the next one's to pick it sooner */
        private const val LOCK_MARGIN = 6.0
        /** The time constant, in seconds of sound, over which each key offset's evidence fades */
        private const val EVIDENCE_SECONDS = 20.0
        /** The furthest, as a log likelihood, any key offset's evidence falls behind the best one's */
        private const val MAX_EVIDENCE_GAP = 30.0
        /** How much higher another key offset's log likelihood plus prior must be than the chosen one's to switch to it */
        private const val SWITCH_MARGIN = 8.0
        /** How many seconds of sound another key offset must stay [SWITCH_MARGIN] ahead before switching to it */
        private const val SWITCH_SECONDS = 3.0
        /** How much less likely, as a log, every other key offset is when calibrating on this tab found one */
        private const val KNOWN_KEY_PRIOR = 3.0
        /** Key offsets weighted less than this, relative to the likeliest, are left out of the mixture */
        private const val MIN_MIX_WEIGHT = 1e-6

        /** How many chords either side of a chord tapped near the belief is spread over */
        private const val NEAR_CHORDS = 2
        /** How many chords either side of the chord scrolled to the reading line the belief is spread over */
        private const val SCROLLED_CHORDS = 4

        /** The time constant [agreement] is smoothed with, in seconds */
        private const val AGREEMENT_SECONDS = 2.0
        /** Below this [agreement], the status is lost */
        private const val LOST_AGREEMENT = -0.25

        /** How far each frame moves [fluxMean] and [fluxDeviation], from 0 to 1 */
        private const val FLUX_SMOOTHING = 0.05
        /** How many [fluxDeviation]s above [fluxMean] the flux must be for an onset */
        private const val ONSET_DEVIATIONS = 2.5
        /** The least flux that can be an onset */
        private const val MIN_ONSET_FLUX = 1e-3
        /** The shortest time between two onsets */
        private const val ONSET_REFRACTORY_MS = 120L
        /** How far back onsets are counted for the strumming rate */
        private const val ONSET_RATE_WINDOW_MS = 4000L
        /** From this many onsets a second, the player counts as strumming */
        private const val MIN_STRUM_RATE = 1.0
        /** While strumming, the share of the usual chance of moving on that frames between strums get */
        private const val BETWEEN_STRUMS_SHARE = 0.1
    }
}
