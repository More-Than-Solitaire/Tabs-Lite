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

/** How sure chord following is of where the player is */
enum class ChordFollowStatus {
    /** Still working out which key the player is in (capo or tuning), or nothing heard yet */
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
 * How long each chord usually lasts is learned as the player goes, which is what moves it through
 * repeated chords that sound the same. It never reads the clock, so tests can run it at any speed.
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
    /** For each key offset, the log likelihood of the audio heard since the last [seed] */
    private val logLikelihood = DoubleArray(12)
    /** For each key offset and [distinct] chord, how well the latest frame matches it, from -1 to 1 */
    private val scores = Array(12) { DoubleArray(distinct.size) }
    /** The key offset worked out, or null while still searching for it */
    private var lockedOffset: Int? = knownKeyOffset?.let { ((it % 12) + 12) % 12 }
    /** Seconds of audio heard while searching for the key offset */
    private var searchSeconds = 0.0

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
    /** When the status became lost, or null while it isn't */
    private var lostSinceMs: Long? = null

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
        if (lockedOffset == null) ChordFollowStatus.Listening else ChordFollowStatus.Following,
        lockedOffset,
    )
        private set

    init {
        seed(committed)
    }

    /** Moves the position to [eventIndex], restarting the belief there */
    fun seek(eventIndex: Int) {
        committed = eventIndex.coerceIn(0, n - 1)
        floor = committed
        candidate = null
        lastCommitWasChange = false
        lastCommitMs = null
        agreement = 0.0
        lostSinceMs = null
        seed(committed)
        state = state.copy(eventIndex = committed, confidence = 1.0)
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
        if (best < calibration.minMatch) {
            lastFrameUse = FrameUse.NoMatch
            return unplaced(dt)
        }
        lastFrameUse = FrameUse.Used

        val onset = detectOnset(frame.flux, timeMs)
        val advance = advanceProbability(dt, onset, timeMs)
        for (offset in offsets) {
            logLikelihood[offset] += step(beliefs[offset], scores[offset], best, advance)
        }

        val locked = lockedOffset
        if (locked == null) {
            searchSeconds += dt
            tryLock()
            if (lockedOffset == null) {
                state = state.copy(status = ChordFollowStatus.Listening)
                return unplaced(dt)
            }
            return withStruggling()
        }

        val belief = beliefs[locked]
        updateCommitted(belief, timeMs)
        updateStatus(scores[locked], dt, timeMs)
        state = ChordFollowState(committed, belief[committed], state.status, locked)
        return if (state.status == ChordFollowStatus.Following) withStruggling() else unplaced(dt)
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

    /** Picks the key offset once one clearly explains the audio better than the rest, or after [MAX_SEARCH_SECONDS] */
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

    /** The log prior of a key offset: highest for the capo's, then for none, then the rest */
    private fun logPrior(offset: Int): Double = when (offset) {
        ((capo % 12) + 12) % 12 -> 0.0
        0 -> -1.0
        else -> -3.0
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

    /** Sets the status from [agreement], and starts working out the key offset again after [RELOCK_AFTER_MS] lost */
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

    /** Puts nearly all of every offset's belief on [index] and resets their log likelihoods */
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

        /** The time constant [agreement] is smoothed with, in seconds */
        private const val AGREEMENT_SECONDS = 2.0
        /** Below this [agreement], the status is lost */
        private const val LOST_AGREEMENT = -0.25
        /** How long the status stays lost before the key offset is worked out again */
        private const val RELOCK_AFTER_MS = 15_000L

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
