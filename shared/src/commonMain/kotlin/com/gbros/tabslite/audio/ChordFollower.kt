package com.gbros.tabslite.audio

import com.gbros.tabslite.data.chord.ChordSequence
import kotlin.math.abs
import kotlin.math.exp
import kotlin.math.ln

/**
 * How sure chord following is of where the player is
 */
enum class ChordFollowStatus {
    /** Still working out which key the player is in (capo or tuning), or nothing heard yet */
    Listening,

    /** What's being played matches the tab around the current chord */
    Following,

    /** What's being played doesn't match the current chord; the position is held until it does */
    Lost,
}

/**
 * Where chord following thinks the player is
 *
 * @param eventIndex The index in [ChordSequence.events] of the chord being played
 * @param confidence How likely that position is, from 0 to 1
 * @param keyOffset Semitones between the chords as shown and as played (e.g. 2 for a capo on the
 * 2nd fret), or null while still working it out
 */
data class ChordFollowState(
    val eventIndex: Int,
    val confidence: Double,
    val status: ChordFollowStatus,
    val keyOffset: Int?,
)

/**
 * Follows a player through the chords of a tab from what the microphone hears, so the tab can
 * scroll along with them.
 *
 * It's a hidden Markov model over positions in the [ChordSequence]: from each chord the player
 * either keeps playing it, moves to the next one (or skips one or two), or jumps back to the start
 * of a section to repeat it. Each [ChromaFrame] is compared with the chords' templates to weigh
 * those positions. How long each chord usually lasts is learned as the player goes, which is what
 * moves it through repeated chords (C then C again) that sound the same.
 *
 * Chords in a tab are often written as shapes relative to a capo, and the tuning may differ too,
 * so the offset between written and heard chords is worked out first by following with all 12
 * offsets at once and keeping the one that explains the audio best.
 *
 * It never reads the clock (times are passed in), so tests can run it at any speed.
 *
 * @param sequence The chords to follow. Must not be empty.
 * @param capo The tab's capo fret, the most likely key offset
 * @param startIndex Where the player is starting
 */
class ChordFollower(
    private val sequence: ChordSequence,
    private val capo: Int = 0,
    startIndex: Int = 0,
) {
    private val events = sequence.events
    private val n = events.size

    init {
        require(n > 0) { "Nothing to follow" }
    }

    private val distinct = sequence.distinctChords
    private val chordOf = IntArray(n) { i -> distinct.indexOfFirst { it.name == events[i].name } }

    /** templates[offset][distinct chord] */
    private val templates = Array(12) { offset ->
        Array(distinct.size) { d -> ChordTemplate.of(distinct[d].pitchClasses, distinct[d].root, distinct[d].bass, offset) }
    }

    /** For each position, the section starts at least two chords before it (places to jump back to) */
    private val backTargets: Array<IntArray> = Array(n) { i -> sequence.sectionStarts.filter { it < i - 1 }.toIntArray() }

    private val beliefs = Array(12) { DoubleArray(n) }
    private val scratch = DoubleArray(n)
    private val logLikelihood = DoubleArray(12)
    private val scores = Array(12) { DoubleArray(distinct.size) }
    private var lockedOffset: Int? = null
    private var searchSeconds = 0.0

    private var committed = startIndex.coerceIn(0, n - 1)
    private var candidate: Int? = null
    private var candidateSinceMs = 0L
    private var lastTimeMs: Long? = null

    /** Learned average seconds per chord */
    var secondsPerChord: Double = DEFAULT_SECONDS_PER_CHORD
        private set
    private var lastCommitMs: Long? = null
    private var lastCommitWasChange = false

    private var agreement = 0.0
    private var lostSinceMs: Long? = null

    private var fluxMean = 0.0
    private var fluxDeviation = 0.0
    private var lastOnsetMs: Long? = null
    private val recentOnsets = ArrayDeque<Long>()

    var state: ChordFollowState = ChordFollowState(committed, 1.0, ChordFollowStatus.Listening, null)
        private set

    init {
        seed(committed)
    }

    /**
     * Take the player's position from somewhere else (e.g. they scrolled the tab by hand)
     */
    fun seek(eventIndex: Int) {
        committed = eventIndex.coerceIn(0, n - 1)
        candidate = null
        lastCommitWasChange = false
        lastCommitMs = null
        agreement = 0.0
        lostSinceMs = null
        seed(committed)
        state = state.copy(eventIndex = committed, confidence = 1.0)
    }

    /**
     * Update the position with the next block of audio
     *
     * @param timeMs When the block was heard, in milliseconds from any fixed starting point
     */
    fun process(frame: ChromaFrame, timeMs: Long): ChordFollowState {
        val dt = (lastTimeMs?.let { (timeMs - it) / 1000.0 } ?: DEFAULT_FRAME_SECONDS).coerceIn(0.0, MAX_FRAME_SECONDS)
        lastTimeMs = timeMs

        // hold the position through silence and noise
        if (frame.isSilent || frame.flatness > MAX_FLATNESS) return state

        val offsets = lockedOffset?.let { it..it } ?: 0..11
        var best = Double.NEGATIVE_INFINITY
        for (offset in offsets) {
            for (d in distinct.indices) {
                val score = ChordTemplate.match(frame.chroma, templates[offset][d])
                scores[offset][d] = score
                if (score > best) best = score
            }
        }
        // nothing in the song sounds like this: someone talking, or noodling between songs
        if (best < MIN_MATCH) return state

        val onset = detectOnset(frame.flux, timeMs)
        val advance = advanceProbability(dt, onset, timeMs)
        for (offset in offsets) {
            logLikelihood[offset] += step(beliefs[offset], scores[offset], best, advance)
        }

        val locked = lockedOffset
        if (locked == null) {
            searchSeconds += dt
            tryLock()
            state = state.copy(status = ChordFollowStatus.Listening)
            return state
        }

        val belief = beliefs[locked]
        updateCommitted(belief, timeMs)
        updateStatus(scores[locked], dt, timeMs)
        state = ChordFollowState(committed, belief[committed], state.status, locked)
        return state
    }

    /**
     * Move each position's probability along the transitions, weigh it by how well its chord
     * matches what's heard, and normalize.
     *
     * @return The log of the normalizer: how well this offset explains the frame
     */
    private fun step(belief: DoubleArray, chordScores: DoubleArray, best: Double, advance: Double): Double {
        scratch.fill(0.0)
        for (i in 0 until n) {
            val mass = belief[i]
            if (mass < 1e-15) continue
            val forward = minOf(n - 1 - i, SKIP_WEIGHTS.size)
            val back = backTargets[i]
            // The last chord has nothing to move on to, so the player stays on it once they're there. Until then
            // it's left at the same rate as the others, or it would only ever gain: in a song that starts and
            // ends on the same chord, staying on the first one would slowly move the position to the last.
            val moveAway = if (forward > 0 || i != committed) advance else 0.0
            val jumpBack = if (back.isNotEmpty()) advance * BACK_JUMP_SHARE else 0.0
            scratch[i] += mass * (1 - moveAway - jumpBack)
            if (forward > 0) {
                var total = 0.0
                for (s in 0 until forward) total += SKIP_WEIGHTS[s]
                for (s in 0 until forward) scratch[i + 1 + s] += mass * moveAway * SKIP_WEIGHTS[s] / total
            }
            for (target in back) scratch[target] += mass * jumpBack / back.size
        }

        var sum = 0.0
        for (i in 0 until n) {
            val prior = (1 - RECOVERY) * scratch[i] + RECOVERY / n
            val value = prior * exp(SHARPNESS * (chordScores[chordOf[i]] - best))
            belief[i] = value
            sum += value
        }
        for (i in 0 until n) belief[i] /= sum
        return ln(sum)
    }

    /**
     * The chance per frame of moving on to the next chord. When the player is strumming, chords
     * change on strums, so the chance is concentrated on onset frames; the average rate still
     * matches [secondsPerChord].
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
     * Pick the key offset once one clearly explains the audio better than the rest
     */
    private fun tryLock() {
        if (searchSeconds < MIN_SEARCH_SECONDS) return
        val ranked = (0 until 12).sortedByDescending { logLikelihood[it] + logPrior(it) }
        val margin = logLikelihood[ranked[0]] + logPrior(ranked[0]) - logLikelihood[ranked[1]] - logPrior(ranked[1])
        if (margin < LOCK_MARGIN && searchSeconds < MAX_SEARCH_SECONDS) return

        val offset = ranked[0]
        lockedOffset = offset
        val belief = beliefs[offset]
        val likeliest = belief.indices.maxBy { belief[it] }
        if (belief[likeliest] >= COMMIT_PROBABILITY) {
            committed = likeliest
        }
        candidate = null
        agreement = 0.0
        state = ChordFollowState(committed, belief[committed], ChordFollowStatus.Following, offset)
    }

    private fun logPrior(offset: Int): Double = when (offset) {
        ((capo % 12) + 12) % 12 -> 0.0
        0 -> -1.0
        else -> -3.0
    }

    private fun updateCommitted(belief: DoubleArray, timeMs: Long) {
        val likeliest = belief.indices.maxBy { belief[it] }
        if (likeliest == committed) {
            candidate = null
            return
        }
        val nearForward = likeliest - committed in 1..SKIP_WEIGHTS.size + 1
        val threshold = if (nearForward) COMMIT_PROBABILITY else JUMP_PROBABILITY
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

    private fun updateStatus(chordScores: DoubleArray, dt: Double, timeMs: Long) {
        val difference = chordScores[chordOf[committed]] - chordScores.max()
        agreement += (1 - exp(-dt / AGREEMENT_SECONDS)) * (difference - agreement)
        val lost = agreement < LOST_AGREEMENT
        if (lost) {
            val since = lostSinceMs ?: timeMs.also { lostSinceMs = it }
            if (timeMs - since >= RELOCK_AFTER_MS) {
                // maybe the capo moved: work out the key again from here
                lockedOffset = null
                searchSeconds = 0.0
                lostSinceMs = null
                seed(committed)
                state = state.copy(status = ChordFollowStatus.Listening, keyOffset = null)
                return
            }
        } else {
            lostSinceMs = null
        }
        state = state.copy(status = if (lost) ChordFollowStatus.Lost else ChordFollowStatus.Following)
    }

    private fun seed(index: Int) {
        for (offset in 0 until 12) {
            val belief = beliefs[offset]
            belief.fill(RECOVERY / n)
            belief[index] += 1 - RECOVERY
            logLikelihood[offset] = 0.0
        }
        if (lockedOffset == null) searchSeconds = 0.0
    }

    companion object {
        /** Frames flatter than this are noise, not notes */
        const val MAX_FLATNESS = 0.3

        /** Frames that match no chord in the song better than this are ignored */
        private const val MIN_MATCH = 0.45

        /** How sharply the chord match separates positions */
        private const val SHARPNESS = 5.0

        /** Relative chance of moving on by 1, 2 or 3 chords */
        private val SKIP_WEIGHTS = doubleArrayOf(0.85, 0.12, 0.03)

        /** Share of the advance chance that goes to jumping back to a section start */
        private const val BACK_JUMP_SHARE = 0.05

        /** Probability spread evenly over every position, so it can recover from a wrong turn */
        private const val RECOVERY = 1e-4

        private const val MAX_ADVANCE = 0.6
        private const val DEFAULT_SECONDS_PER_CHORD = 2.0
        private const val MIN_SECONDS_PER_CHORD = 0.4
        private const val MAX_SECONDS_PER_CHORD = 8.0
        private const val TEMPO_SMOOTHING = 0.3
        /** The time between frames when it isn't known yet: [ChordFollowListener]'s hop of 2048 samples at 48 kHz */
        private const val DEFAULT_FRAME_SECONDS = 0.043
        private const val MAX_FRAME_SECONDS = 0.5

        private const val COMMIT_PROBABILITY = 0.5
        private const val JUMP_PROBABILITY = 0.6
        private const val FORWARD_HOLD_MS = 120L
        private const val JUMP_HOLD_MS = 1000L

        private const val MIN_SEARCH_SECONDS = 2.5
        private const val MAX_SEARCH_SECONDS = 10.0
        private const val LOCK_MARGIN = 6.0

        private const val AGREEMENT_SECONDS = 2.0
        private const val LOST_AGREEMENT = -0.25
        private const val RELOCK_AFTER_MS = 15_000L

        private const val FLUX_SMOOTHING = 0.05
        private const val ONSET_DEVIATIONS = 2.5
        private const val MIN_ONSET_FLUX = 1e-3
        private const val ONSET_REFRACTORY_MS = 120L
        private const val ONSET_RATE_WINDOW_MS = 4000L
        private const val MIN_STRUM_RATE = 1.0
        private const val BETWEEN_STRUMS_SHARE = 0.1
    }
}
