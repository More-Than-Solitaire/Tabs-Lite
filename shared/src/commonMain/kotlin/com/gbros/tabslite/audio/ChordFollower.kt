package com.gbros.tabslite.audio

import com.gbros.tabslite.data.chord.ChordSequence
import kotlin.math.abs
import kotlin.math.exp
import kotlin.math.log2
import kotlin.math.roundToInt
import kotlin.math.sqrt

/** What [ChordFollower.process] did with a frame */
enum class FrameUse {
    /** Quieter than the calibration's quietest sound, so ignored */
    Silent,

    /** Too flat a spectrum to be notes */
    Noise,

    /** Nothing in the song matched it well enough in the key being followed; it may still have weighed the keys */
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

    /** They scrolled it to the reading line: only a hint, since they may just be reading ahead */
    Scrolled,
}

/** How sure chord following is of where the player is */
enum class ChordFollowStatus {
    /** Still working out which key the player is in (capo or tuning), or nothing heard yet; the position still moves */
    Listening,

    Following,

    /** The position is held until what's played matches the followed chords well again */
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
 * A hidden Markov model over the key offset and the position together. How long each chord usually lasts is learned as the player goes,
 * which moves it through repeated chords that sound the same. It never reads the clock, so tests can run it at any speed.
 */
class ChordFollower(
    /** The chords to follow; must not be empty */
    private val sequence: ChordSequence,
    /** The tab's capo fret, the likeliest key offset after none */
    private val capo: Int = 0,
    startIndex: Int = 0,
    /** How to read the audio: the defaults, or fitted to the player */
    private val calibration: ChordFollowCalibration = ChordFollowCalibration.DEFAULT,
    /** The key offset, if it's already known (from calibrating on this tab), so it's followed from the start; 0..11 */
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
    /**
     * For each event, the index in [distinct] of the first chord with its notes, which it's matched as: D/F# has D's notes,
     * so only the lowest note heard ([bassOf]) tells them apart, and without one moving between them is timing (ANDROID-7D)
     */
    private val chordOf = IntArray(n) { i -> distinct.indexOfFirst { it.pitchClasses == events[i].pitchClasses } }

    /** For each event, the pitch class its lowest note should be (C = 0): a slash chord's bass, else its root */
    private val bassOf = IntArray(n) { events[it].bass ?: events[it].root }

    /**
     * For each [chordOf] index, the basses (a bit per pitch class) of the chords with those notes; more than one bit
     * means the bass is what tells them apart
     */
    private val bassesOf = IntArray(distinct.size).also { masks -> for (i in 0 until n) masks[chordOf[i]] = masks[chordOf[i]] or (1 shl bassOf[i]) }

    /** templates[offset][distinct chord], mean removed and unit length, so a dot product with a centred frame is [ChordTemplate.match] */
    private val templates = Array(12) { offset ->
        Array(distinct.size) { d ->
            val template = ChordTemplate.of(distinct[d].pitchClasses, distinct[d].root, distinct[d].bass, offset, calibration)
            centred(template, DoubleArray(12)) ?: DoubleArray(12)
        }
    }

    /**
     * Like [templates], but of each chord's simpler forms (A for A6), as players often leave the added notes out or they fade first.
     * Empty for a plain chord; more than one where chords with the same notes have different roots (A6 and F#m7).
     */
    private val simplerTemplates = Array(12) { offset ->
        Array(distinct.size) { d ->
            (0 until n).filter { chordOf[it] == d }.map { events[it] }.distinctBy { it.root }.mapNotNull { chord ->
                val simpler = ChordTemplate.simplified(chord.pitchClasses, chord.root)
                if (simpler == chord.pitchClasses) return@mapNotNull null
                centred(ChordTemplate.of(simpler, chord.root, null, offset, calibration), DoubleArray(12))
            }
        }
    }

    /** For each position, the section starts at least two chords before it (places to jump back to), in order */
    private val backTargets: Array<IntArray> = Array(n) { i -> sequence.sectionStarts.filter { it < i - 1 }.sorted().toIntArray() }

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

    /** The chord the player last tapped (or a scroll went back to); following never moves before it (ANDROID-7A) */
    private var floor = startIndex.coerceIn(0, n - 1)

    /**
     * The last chord on the player's screen, or null if unknown. The position never moves past it (or past
     * [MAX_LINES_AHEAD] lines) except to the next two chords, since the player plays what they can see (ANDROID-76).
     */
    var lastVisibleEventIndex: Int? = null

    /** The probability of each key offset and position together, alpha[offset][position]; sums to 1 over both */
    private val alpha = Array(12) { DoubleArray(n) }
    /** For each key offset, its probability: alpha's sum over positions */
    private val keyProbability = DoubleArray(12)
    /** Working space for [transition] */
    private val scratch = DoubleArray(n)
    /** The probability of each position: over all key offsets while none is chosen, else in the chosen one */
    private val positionBelief = DoubleArray(n)
    /** For each key offset and [distinct] chord, how well the latest frame matches it, from -1 to 1 */
    private val scores = Array(12) { DoubleArray(distinct.size) }
    /** For each key offset and [distinct] chord, the latest frame's likelihood relative to that offset's best chord */
    private val likelihoods = Array(12) { DoubleArray(distinct.size) }
    /** For each key offset, its best score in [scores] */
    private val bestScores = DoubleArray(12)

    /** The latest chroma, smoothed until the chord changes, at unit length; all zeros before the first frame */
    private val smoothed = DoubleArray(12)
    /** [smoothed], mean removed and at unit length, as matched against [templates] */
    private val frameCentred = DoubleArray(12)

    /** The key offset found by calibrating on this tab, 0..11, or null */
    private val knownOffset: Int? = knownKeyOffset?.let { ((it % 12) + 12) % 12 }
    /** The key offset being followed, or null while still working it out */
    private var chosenOffset: Int? = knownOffset
    /** Seconds of sound heard while working out the first key offset */
    private var searchSeconds = 0.0
    /** A key offset at least [KEY_PROBABILITY] likely other than [chosenOffset], or null */
    private var challenger: Int? = null
    /** Seconds of sound [challenger] has stayed likeliest for */
    private var challengerSeconds = 0.0
    /** For each key offset, how many chord changes its likeliest position has moved through since it became likelier than [chosenOffset]; -1 while it isn't */
    private val changesWhileLikelier = IntArray(12) { -1 }
    /** For each key offset, where its likeliest position was at its last counted change */
    private val likelierAt = IntArray(12)
    /** Seconds of sound after a tap during which a key that explains the tapped chord is switched to without waiting for chord changes */
    private var tapTrustSeconds = 0.0
    /** How many times [seek] has been called */
    private var seeks = 0
    /** For each key offset, [seeks] when [likelierAt] was last set */
    private val likelierAtSeeks = IntArray(12)
    /** For each key offset, whether one of its [changesWhileLikelier] was counted across a seek */
    private val countedAcrossSeek = BooleanArray(12)

    /** Counts of what may be costing accuracy, for usage metrics */
    val diagnostics = ChordFollowDiagnostics()
    /** The chords just tapped, which are waited for while the last chord may still ring; null when not waiting */
    private var graceChords: IntRange? = null
    /** Seconds of sound left to wait for [graceChords] */
    private var graceSeconds = 0.0
    /** What was heard when the player tapped (centred chroma), the chord that may still ring; null if nothing yet */
    private var graceSound: DoubleArray? = null
    /** The last chord a move to was held back (counted in [ChordFollowDiagnostics.heldMoves] once), or -1 */
    private var heldAt = -1
    /** The shortest chord length learned, in seconds, of which longer ones are mostly whole multiples; null before any */
    var unitSeconds: Double? = null
        private set
    /** Seconds of sound [challenger] has explained better than the followed key by, summed: its best match less the followed key's */
    private var challengerGain = 0.0
    /** Whether [challenger] has been counted in [ChordFollowDiagnostics.keySwitchesRefused] */
    private var challengerRefused = false

    /** Whether the chroma average has started again since the last chord change [commit] moved to */
    private var resetSinceChange = false
    /** Seconds of silence since [commit] last moved the position */
    private var silentSinceCommitSeconds = 0.0
    /** Seconds of silence since sound was last used */
    private var pausedSeconds = 0.0
    /** Whether an onset was heard in a frame not yet used (dropped as noise, say), so the next used frame counts as one */
    private var onsetPending = false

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
    /** How many onsets were heard in about the last [ONSET_RATE_WINDOW_MS], for tests */
    internal val recentOnsetCount: Int get() = recentOnsets.size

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
     * Moves the position to [eventIndex], spread over the chords beside it unless [precision] is exact. After a tap it waits a moment and works
     * out the key again: players tap the chord they're about to play while the last one rings (ANDROID-7F). A scroll says less (ANDROID-7G).
     */
    fun seek(eventIndex: Int, precision: SeekPrecision = SeekPrecision.Exact) {
        val center = eventIndex.coerceIn(0, n - 1)
        committed = center
        seeks++
        val around = when (precision) {
            SeekPrecision.Exact -> center..center
            SeekPrecision.Near -> around(center, NEAR_CHORDS)
            SeekPrecision.Scrolled -> around(center, SCROLLED_CHORDS)
        }
        floor = around.first
        candidate = null
        heldAt = -1
        lastCommitWasChange = false
        lastCommitMs = null
        agreement = 0.0
        challenger = null
        if (precision == SeekPrecision.Scrolled) {
            graceChords = null
        } else {
            tapTrustSeconds = TAP_TRUST_SECONDS
            graceChords = around
            graceSeconds = TAP_GRACE_SECONDS
            graceSound = centred(smoothed, DoubleArray(12))
            diagnostics.tapGraces++
        }
        // A correction is nearly always of the position, so how likely each key is stays as it was. Players often tap
        // the chord they're about to play, so the position isn't held there either.
        seed(around, committed, keepKeys = true)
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
        if (frame.isSilent || frame.rms < calibration.minRms) {
            silentSinceCommitSeconds += dt
            pausedSeconds += dt
            return state
        }
        // A strum's attack is broadband, so its frame is often dropped as noise below: look for onsets first
        if (detectOnset(frame.flux, timeMs)) onsetPending = true
        lastFrameUse = FrameUse.Noise
        val decay = exp(-dt / STRUGGLE_WINDOW_SECONDS)
        heardSeconds = heardSeconds * decay + dt
        unplacedSeconds *= decay
        totalHeardSeconds += dt
        if (frame.flatness > calibration.maxFlatness) return unplaced(dt)

        if (!smooth(frame.chroma, dt)) return unplaced(dt)
        val best = match()
        // nothing in the song sounds like this in any key: someone talking, or noodling between songs
        if (best < calibration.minMatch) {
            lastFrameUse = FrameUse.NoMatch
            return unplaced(dt)
        }

        if (waitingForTapped(dt)) {
            // the strums of the chord still ringing aren't the tapped chord's
            onsetPending = false
            lastFrameUse = FrameUse.Used
            return withStruggling()
        }

        // Players stop to work a chord out rather than pause following, and a chord's fading tail sounds like others, so what
        // it suggested would move the position on with the first sounds after the pause (ANDROID-BD)
        if (pausedSeconds >= PAUSE_SECONDS) {
            seed(committed..committed, committed, keepKeys = true)
            candidate = null
        }
        pausedSeconds = 0.0

        val onset = onsetPending
        onsetPending = false
        tapTrustSeconds -= dt
        // Successive frames overlap about four times, so their evidence isn't independent; sharpness (which calibration
        // fits) absorbs that, and is per frame of the usual length, so other frame rates weigh the same per second
        val weight = calibration.sharpness * (dt / DEFAULT_FRAME_SECONDS).coerceAtMost(1.0)
        likelihoods(best, weight)
        heardBass = if (frame.lowestHz > 0) pitchClassOf(frame.lowestHz) else -1
        wrongBassFactor = exp(-weight * BASS_GAP)
        val advance = advanceProbability(dt, onset, timeMs, secondsPerChord)
        val unit = unitSeconds?.takeIf { diagnostics.tempoSamples >= MIN_UNIT_SAMPLES }
        update(advance, unit?.let { advanceProbability(dt, onset, timeMs, it) } ?: advance, dt)
        chooseOffset(dt)

        val chosen = chosenOffset
        if (bestScores[chosen ?: likeliestOffset()] < calibration.minMatch) {
            lastFrameUse = FrameUse.NoMatch
            if (chosen == null) state = state.copy(status = ChordFollowStatus.Listening, keyOffset = null)
            return unplaced(dt)
        }
        lastFrameUse = FrameUse.Used

        // until a key is chosen the position comes from every key, so it moves from the first chord change
        fillPositionBelief(chosen)
        updateCommitted(positionBelief, timeMs, chosen, best)
        if (chosen == null) {
            state = ChordFollowState(committed, positionBelief[committed], ChordFollowStatus.Listening, null, state.struggling)
            return unplaced(dt)
        }
        updateStatus(scores[chosen], dt)
        state = ChordFollowState(committed, positionBelief[committed], state.status, chosen, state.struggling)
        return if (state.status == ChordFollowStatus.Following) withStruggling() else unplaced(dt)
    }

    /**
     * Brings [smoothed] up to date with [chroma] and centres it into [frameCentred]; false if the frame has no pitch to match. Averaging until
     * the chord changes fills in picked notes, which ring one by one, and starting again at a change keeps strummed changes prompt.
     */
    private fun smooth(chroma: DoubleArray, dt: Double): Boolean {
        if (centred(chroma, frameCentred) == null) return false
        val hasSmoothed = smoothed.any { it != 0.0 }
        val changed = !hasSmoothed || dot(frameCentred, centred(smoothed, scratchCentred) ?: frameCentred) < CHANGE_CORRELATION
        if (changed) {
            if (hasSmoothed) {
                diagnostics.smoothResets++
                resetSinceChange = true
            }
            chroma.copyInto(smoothed)
        } else {
            val keep = exp(-dt / SMOOTH_SECONDS)
            for (p in 0 until 12) smoothed[p] = keep * smoothed[p] + (1 - keep) * chroma[p]
        }
        return centred(smoothed, frameCentred) != null
    }

    /** Working space for [smooth] */
    private val scratchCentred = DoubleArray(12)

    /**
     * Whether it's still waiting for the chords just tapped, so this frame (the chord heard at the tap, still ringing)
     * shouldn't move anything; stops waiting once one of them or anything else is heard, or after [TAP_GRACE_SECONDS] of sound
     */
    private fun waitingForTapped(dt: Double): Boolean {
        val tapped = graceChords ?: return false
        val key = chosenOffset ?: likeliestOffset()
        val keyScores = scores[key]
        val ringing = graceSound?.let { dot(frameCentred, it) >= RINGING_CORRELATION } ?: false
        if (!ringing || tapped.any { keyScores[chordOf[it]] >= bestScores[key] - WELL_MATCHED_GAP }) {
            graceChords = null
            return false
        }
        graceSeconds -= dt
        if (graceSeconds > 0) return true
        graceChords = null
        diagnostics.tapGracesTimedOut++
        return false
    }

    /** Fills [scores] and [bestScores] from [frameCentred]; returns the best score over every key offset */
    private fun match(): Double {
        var best = Double.NEGATIVE_INFINITY
        for (offset in 0 until 12) {
            var offsetBest = Double.NEGATIVE_INFINITY
            val offsetScores = scores[offset]
            for (d in distinct.indices) {
                var score = dot(frameCentred, templates[offset][d])
                for (simpler in simplerTemplates[offset][d]) score = maxOf(score, dot(frameCentred, simpler) - SIMPLER_GAP)
                offsetScores[d] = score
                if (score > offsetBest) offsetBest = score
            }
            bestScores[offset] = offsetBest
            if (offsetBest > best) best = offsetBest
        }
        return best
    }

    /**
     * Fills [likelihoods]. A key's best chord falling short of the best in any key costs it at most [FILLER_GAP], or a riff the tab doesn't
     * have would count as strong evidence for whichever key happens to have that chord, and switch to it.
     */
    private fun likelihoods(best: Double, weight: Double) {
        for (offset in 0 until 12) {
            val offsetBest = bestScores[offset]
            val keyFactor = exp(weight * maxOf(offsetBest - best, -FILLER_GAP))
            for (d in distinct.indices) likelihoods[offset][d] = keyFactor * exp(weight * (scores[offset][d] - offsetBest))
        }
    }

    /**
     * One step of the model: each key's position moves on (by [advance], or [advanceRepeat] to a chord that sounds the same), then the frame
     * weighs every key and position. A key the frame sounds like nothing in learns nothing about the position; only its probability falls.
     */
    private fun update(advance: Double, advanceRepeat: Double, dt: Double) {
        val reach = reach()
        for (offset in 0 until 12) {
            if (bestScores[offset] >= calibration.minMatch) transition(alpha[offset], advance, advanceRepeat, reach)
        }

        // A capo moved: the key changes, the place in the song doesn't. The followed key takes no positions from the
        // others, or one that explains the audio far better would drag the followed position to its own chords.
        val change = 1 - exp(-dt / KEY_CHANGE_SECONDS)
        val chosen = chosenOffset
        val receivers = if (chosen == null) 12 else 11
        for (i in 0 until n) {
            var total = 0.0
            for (offset in 0 until 12) total += alpha[offset][i]
            if (total == 0.0) continue
            for (offset in 0 until 12) {
                val received = if (offset == chosen) 0.0 else change * total / receivers
                alpha[offset][i] = (1 - change) * alpha[offset][i] + received
            }
        }

        var sum = 0.0
        for (offset in 0 until 12) {
            val belief = alpha[offset]
            val offsetLikelihoods = likelihoods[offset]
            if (bestScores[offset] >= calibration.minMatch) {
                for (i in 0 until n) {
                    belief[i] *= offsetLikelihoods[chordOf[i]] * bassFactor(offset, i)
                    sum += belief[i]
                }
            } else {
                val keyFactor = offsetLikelihoods.max()
                for (i in 0 until n) {
                    belief[i] *= keyFactor
                    sum += belief[i]
                }
            }
        }
        if (sum <= 0.0 || sum.isNaN()) {
            seed(committed..committed, committed)
            return
        }
        for (offset in 0 until 12) {
            var offsetSum = 0.0
            val belief = alpha[offset]
            for (i in 0 until n) {
                belief[i] /= sum
                offsetSum += belief[i]
            }
            keyProbability[offset] = offsetSum
        }
    }

    /**
     * Moves [belief] (one key's positions) on by [advance] ([advanceRepeat] where the next chord sounds the same), within [floor]..[reach],
     * keeping its total. A little goes back to section starts and nearby, to recover from a missed chord.
     */
    private fun transition(belief: DoubleArray, advance: Double, advanceRepeat: Double, reach: Int) {
        var mass = 0.0
        for (i in 0 until n) mass += belief[i]
        if (mass == 0.0) return
        scratch.fill(0.0)
        for (i in floor..reach) {
            val here = belief[i]
            if (here < 1e-300) continue
            val forward = minOf(n - 1 - i, SKIP_WEIGHTS.size)
            val back = backTargets[i]
            val firstBack = firstAtLeast(back, floor)
            val backCount = back.size - firstBack
            // The last chord is left as fast as the others until the player is on it, or a song starting and ending on one chord would drift to the end.
            // Only timing moves through chords that sound the same, and those last a bar each though others are held for two (ANDROID-7E).
            val rate = if (forward > 0 && chordOf[i + 1] == chordOf[i]) advanceRepeat else advance
            val moveAway = if (forward > 0 || i != committed) rate else 0.0
            val jumpBack = if (backCount > 0) rate * BACK_JUMP_SHARE else 0.0
            scratch[i] += here * (1 - moveAway - jumpBack)
            if (forward > 0) {
                var total = 0.0
                for (s in 0 until forward) total += SKIP_WEIGHTS[s]
                for (s in 0 until forward) scratch[i + 1 + s] += here * moveAway * SKIP_WEIGHTS[s] / total
            }
            for (b in firstBack until back.size) scratch[back[b]] += here * jumpBack / backCount
        }

        // Recovery only reaches positions near the player, mostly just ahead: spread over the whole song,
        // it let a matching verse far ahead win, and the screen jumped off the page (ANDROID-76, 79).
        var recoveryTotal = 0.0
        for (i in floor..reach) recoveryTotal += recoveryWeight(i)
        var kept = 0.0
        for (i in floor..reach) kept += scratch[i]
        // what moved outside floor..reach is dropped, so scale back up to keep this key's probability
        val recovery = if (kept > 0) RECOVERY else 1.0
        for (i in 0 until n) {
            belief[i] = if (i < floor || i > reach) {
                0.0
            } else {
                mass * ((1 - recovery) * (if (kept > 0) scratch[i] / kept else 0.0) + recovery * recoveryWeight(i) / recoveryTotal)
            }
        }
    }

    /** The index of the first value in [sorted] at least [value], or its size if none is */
    private fun firstAtLeast(sorted: IntArray, value: Int): Int {
        var low = 0
        var high = sorted.size
        while (low < high) {
            val middle = (low + high) / 2
            if (sorted[middle] < value) low = middle + 1 else high = middle
        }
        return low
    }

    /**
     * How much the lowest note heard counts against chord [i] in key [offset]: [wrongBassFactor] when it's the bass of
     * another chord with the same notes (the D of a D, heard on a D/F#), else 1
     */
    private fun bassFactor(offset: Int, i: Int): Double {
        if (heardBass < 0) return 1.0
        val bass = ((heardBass - offset) % 12 + 12) % 12
        val basses = bassesOf[chordOf[i]]
        return if (bass != bassOf[i] && basses and (1 shl bass) != 0) wrongBassFactor else 1.0
    }

    /** The pitch class of the lowest note in the latest frame, C = 0, or -1 if none stood out */
    private var heardBass = -1
    /** [bassFactor]'s factor for this frame, weighed like the chord match */
    private var wrongBassFactor = 1.0

    /** Fills [positionBelief] from the [chosen] key's positions, or from every key's while none is chosen */
    private fun fillPositionBelief(chosen: Int?) {
        if (chosen != null) {
            val mass = keyProbability[chosen]
            for (i in 0 until n) positionBelief[i] = if (mass > 0) alpha[chosen][i] / mass else 0.0
            return
        }
        for (i in 0 until n) {
            var total = 0.0
            for (offset in 0 until 12) total += alpha[offset][i]
            positionBelief[i] = total
        }
    }

    /** The key offset that best explains the audio so far */
    private fun likeliestOffset(): Int {
        var likeliest = 0
        for (offset in 1 until 12) if (keyProbability[offset] > keyProbability[likeliest]) likeliest = offset
        return likeliest
    }

    /** The likeliest position under key [offset] */
    private fun likeliestPosition(offset: Int): Int {
        val belief = alpha[offset]
        var likeliest = 0
        for (i in 1 until n) if (belief[i] > belief[likeliest]) likeliest = i
        return likeliest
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

    /**
     * The chance of moving on in this frame, for chords lasting [seconds] on average. When the player is strumming,
     * chords change on strums, so the chance is concentrated on onset frames; the average rate still matches.
     */
    private fun advanceProbability(dt: Double, onset: Boolean, timeMs: Long, seconds: Double): Double {
        while (recentOnsets.isNotEmpty() && timeMs - recentOnsets.first() > ONSET_RATE_WINDOW_MS) recentOnsets.removeFirst()
        val onsetsPerSecond = recentOnsets.size * 1000.0 / ONSET_RATE_WINDOW_MS
        val probability = if (onsetsPerSecond >= MIN_STRUM_RATE) {
            // frames between strums take their share of the rate from the strums, so the two add up to [seconds]
            if (onset) {
                1 - exp(-(1 - BETWEEN_STRUMS_SHARE) / (seconds * onsetsPerSecond))
            } else {
                (1 - exp(-dt / seconds)) * BETWEEN_STRUMS_SHARE
            }
        } else {
            1 - exp(-dt / seconds)
        }
        return probability.coerceAtMost(MAX_ADVANCE)
    }

    /**
     * Learns [unitSeconds] from a chord's length [sample]: of the last few, each is divided by the whole number of times
     * (up to [MAX_MULTIPLE]) it holds the shortest, and the median taken, so jitter in one doesn't throw it off
     */
    private fun learnUnit(sample: Double) {
        unitSamples.addLast(sample)
        if (unitSamples.size > UNIT_SAMPLES) unitSamples.removeFirst()
        val shortest = unitSamples.min()
        val units = unitSamples.map { it / (it / shortest).roundToInt().coerceIn(1, MAX_MULTIPLE) }.sorted()
        val unit = units[units.size / 2]
        unitSeconds = unit
        val multiple = (sample / unit).roundToInt()
        when {
            multiple !in 1..MAX_MULTIPLE || abs(sample / multiple - unit) > unit * MULTIPLE_TOLERANCE -> diagnostics.tempoOffGridSamples++
            multiple > 1 -> diagnostics.tempoMultipleSamples++
        }
    }

    /** The last [UNIT_SAMPLES] chord lengths learned, in seconds, oldest first */
    private val unitSamples = ArrayDeque<Double>()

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
     * Chooses the first key offset once it's [KEY_PROBABILITY] likely (or the likeliest after [MAX_SEARCH_SECONDS]). Switching also needs
     * [SWITCH_CHANGES] chord changes in the new key, as a held chord or riff fits several keys, except soon after a tap.
     */
    private fun chooseOffset(dt: Double) {
        val chosen = chosenOffset
        val likeliest = likeliestOffset()
        if (chosen == null) {
            searchSeconds += dt
            if (searchSeconds < MIN_SEARCH_SECONDS) return
            if (keyProbability[likeliest] >= KEY_PROBABILITY || searchSeconds >= MAX_SEARCH_SECONDS) choose(likeliest)
            return
        }
        for (offset in 0 until 12) {
            if (offset == chosen || keyProbability[offset] <= keyProbability[chosen]) {
                changesWhileLikelier[offset] = -1
                continue
            }
            val at = likeliestPosition(offset)
            if (changesWhileLikelier[offset] < 0) {
                changesWhileLikelier[offset] = 0
                countedAcrossSeek[offset] = false
            } else if (at > likelierAt[offset] && events[at].name != events[likelierAt[offset]].name) {
                changesWhileLikelier[offset]++
                if (likelierAtSeeks[offset] != seeks) countedAcrossSeek[offset] = true
            } else {
                continue
            }
            likelierAt[offset] = at
            likelierAtSeeks[offset] = seeks
        }
        if (likeliest == chosen || keyProbability[likeliest] < KEY_PROBABILITY) {
            challenger = null
            return
        }
        if (likeliest != challenger) {
            challenger = likeliest
            challengerSeconds = 0.0
            challengerGain = 0.0
            challengerRefused = false
        }
        challengerSeconds += dt
        challengerGain += dt * (bestScores[likeliest] - bestScores[chosen])
        val afterTap = tapTrustSeconds > 0 && challengerSeconds >= TAP_SWITCH_SECONDS
        val provedItself = changesWhileLikelier[likeliest] >= SWITCH_CHANGES && challengerSeconds >= MIN_SWITCH_SECONDS
        if (!afterTap && !provedItself) return
        // A capo moved makes the followed key's chords all sound off, so the new key matches clearly better. Keys that
        // share chords (C and G) match about as well, and switching between them was always wrong in real use.
        if (challengerGain / challengerSeconds < MIN_SWITCH_GAIN) {
            if (!challengerRefused) diagnostics.keySwitchesRefused++
            challengerRefused = true
            return
        }
        if (!afterTap && countedAcrossSeek[likeliest]) diagnostics.switchesCountedAcrossSeek++
        choose(likeliest)
    }

    /** Follows key [offset] from now on */
    private fun choose(offset: Int) {
        chosenOffset = offset
        challenger = null
        changesWhileLikelier.fill(-1)
        candidate = null
        agreement = 0.0
        state = state.copy(status = ChordFollowStatus.Following, keyOffset = offset)
    }

    /**
     * The log prior of a key offset: highest for the one calibrating found, then none, then the capo's, then the rest.
     * Most players play the chords as written, without the capo the tab asks for.
     */
    private fun logPrior(offset: Int): Double {
        val prior = when (offset) {
            0 -> 0.0
            ((capo % 12) + 12) % 12 -> -1.0
            else -> -3.0
        }
        return if (knownOffset == null || offset == knownOffset) prior else prior - KNOWN_KEY_PRIOR
    }

    /**
     * Moves [committed] to the likeliest position in [belief] once it has been likely enough for long enough. While lost, or another key is likelier
     * than [chosen], only to a chord [chosen] matches about as well as [best], or a bad belief would take the player's place with it.
     */
    private fun updateCommitted(belief: DoubleArray, timeMs: Long, chosen: Int?, best: Double) {
        var likeliest = 0
        for (i in 1 until n) if (belief[i] > belief[likeliest]) likeliest = i
        if (likeliest == committed) {
            candidate = null
            return
        }
        val doubtful = chosen != null && (state.status == ChordFollowStatus.Lost || challenger != null)
        if (doubtful && scores[chosen!!][chordOf[likeliest]] < best - WELL_MATCHED_GAP) {
            candidate = null
            return
        }
        val nearForward = likeliest - committed in 1..SKIP_WEIGHTS.size + 1
        // a move on may have skipped chords the player hadn't played yet, so undoing one is easier (ANDROID-BE)
        val nearBack = committed - likeliest in 1..SKIP_WEIGHTS.size
        // going further back is rare (a repeat), and a wrong move back loses the player's place (ANDROID-7A)
        val threshold = when {
            nearForward -> COMMIT_PROBABILITY
            nearBack -> JUMP_PROBABILITY
            likeliest < committed -> BACK_PROBABILITY
            else -> JUMP_PROBABILITY
        }
        if (belief[likeliest] < threshold) {
            candidate = null
            return
        }
        // the player hasn't moved on while what's heard still sounds more like their chord than the next one, however
        // long the tempo says it has been: moving on anyway jumped ahead on a held chord (ANDROID-7D)
        if (chosen != null && likeliest > committed && chordOf[likeliest] != chordOf[committed] &&
            scores[chosen][chordOf[likeliest]] < scores[chosen][chordOf[committed]]
        ) {
            if (heldAt != likeliest) diagnostics.heldMoves++
            heldAt = likeliest
            candidate = null
            return
        }
        if (likeliest != candidate) {
            candidate = likeliest
            candidateSinceMs = timeMs
        }
        val hold = when {
            nearForward -> FORWARD_HOLD_MS
            nearBack -> NEAR_BACK_HOLD_MS
            else -> JUMP_HOLD_MS
        }
        if (timeMs - candidateSinceMs >= hold) commit(likeliest, timeMs)
    }

    /** Moves the position to [index], learning [secondsPerChord] from clear chord changes */
    private fun commit(index: Int, timeMs: Long) {
        val steps = index - committed
        val isChange = steps > 0 && chordOf[index] != chordOf[committed]
        val lastMs = lastCommitMs
        // learn the tempo from clear chord changes only; moving on through a repeated chord is a
        // guess based on the tempo, so learning from it would feed the guess back into itself
        if (isChange && lastCommitWasChange && lastMs != null && steps <= SKIP_WEIGHTS.size + 1) {
            val sample = (timeMs - lastMs) / 1000.0 / steps
            if (sample in MIN_SECONDS_PER_CHORD..MAX_SECONDS_PER_CHORD) {
                diagnostics.tempoSamples++
                if (silentSinceCommitSeconds >= ChordFollowDiagnostics.PAUSE_SECONDS) diagnostics.pausedTempoSamples++
                learnUnit(sample)
                secondsPerChord = (secondsPerChord + TEMPO_SMOOTHING * (sample - secondsPerChord))
                    .coerceIn(MIN_SECONDS_PER_CHORD, MAX_SECONDS_PER_CHORD)
            }
        }
        if (isChange) {
            diagnostics.chordChanges++
            if (!resetSinceChange) diagnostics.changesWithoutReset++
            resetSinceChange = false
        }
        silentSinceCommitSeconds = 0.0
        lastCommitWasChange = isChange
        lastCommitMs = timeMs
        committed = index
        candidate = null
        heldAt = -1
    }

    /** Sets the status from [agreement] */
    private fun updateStatus(chordScores: DoubleArray, dt: Double) {
        var bestChord = Double.NEGATIVE_INFINITY
        for (score in chordScores) if (score > bestChord) bestChord = score
        val difference = chordScores[chordOf[committed]] - bestChord
        agreement += (1 - exp(-dt / AGREEMENT_SECONDS)) * (difference - agreement)
        val lost = agreement < LOST_AGREEMENT
        state = state.copy(status = if (lost) ChordFollowStatus.Lost else ChordFollowStatus.Following)
    }

    /**
     * Puts nearly all of the probability on [around] (most on [center], less the further from it), with each key offset
     * as likely as its prior, or as it was if [keepKeys]
     */
    private fun seed(around: IntRange, center: Int, keepKeys: Boolean = false) {
        var priorTotal = 0.0
        for (offset in 0 until 12) priorTotal += exp(logPrior(offset))
        var spread = 0.0
        for (i in around) spread += 1.0 / (1 + abs(i - center))
        for (offset in 0 until 12) {
            val key = if (keepKeys) keyProbability[offset] else exp(logPrior(offset)) / priorTotal
            val belief = alpha[offset]
            belief.fill(key * RECOVERY / n)
            for (i in around) belief[i] += key * (1 - RECOVERY) / (1 + abs(i - center)) / spread
            keyProbability[offset] = key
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
        /** How far (a share of the unit) a chord length may be from a whole multiple of [unitSeconds] to count as one */
        private const val MULTIPLE_TOLERANCE = 0.2
        /** The most times [unitSeconds] a chord is expected to last */
        private const val MAX_MULTIPLE = 4
        /** How many recent chord lengths [unitSeconds] is learned from */
        private const val UNIT_SAMPLES = 8
        /** Chord lengths learned before [unitSeconds] sets how fast it moves through repeated chords */
        private const val MIN_UNIT_SAMPLES = 3
        /** [ChordFollowListener]'s hop of 2048 samples at 48 kHz */
        private const val DEFAULT_FRAME_SECONDS = 0.043
        /** The longest time between frames counted, in seconds */
        private const val MAX_FRAME_SECONDS = 0.5

        /** How likely a position a few chords ahead must be to move to it */
        private const val COMMIT_PROBABILITY = 0.5
        /** How likely any other position ahead, or one a few chords behind, must be to move to it */
        private const val JUMP_PROBABILITY = 0.6
        /** How likely a position further behind must be to move back to it */
        private const val BACK_PROBABILITY = 0.8
        /** How long a position a few chords ahead must stay the likeliest before moving to it */
        private const val FORWARD_HOLD_MS = 120L
        /** How long a position a few chords behind must stay the likeliest before moving back to it */
        private const val NEAR_BACK_HOLD_MS = 500L
        /** How long any other position must stay the likeliest before moving to it */
        private const val JUMP_HOLD_MS = 1000L
        /** While lost, how far below the best match (a correlation) a chord may be and still be moved to */
        private const val WELL_MATCHED_GAP = 0.1

        /**
         * How much worse (a correlation) a chord's simpler form counts than the chord as written, so a tab with both an A and
         * an A6 still tells them apart
         */
        private const val SIMPLER_GAP = 0.02
        /** Seconds of silence after which following carries on from the chord it was on, whatever else seemed likely before */
        private const val PAUSE_SECONDS = 1.0

        /** The least audio, in seconds, heard before a key offset is chosen */
        private const val MIN_SEARCH_SECONDS = 2.5
        /** After this many seconds of audio the likeliest key offset is chosen, however unsure */
        private const val MAX_SEARCH_SECONDS = 10.0
        /** How likely a key offset must be to choose it, or to switch to it */
        private const val KEY_PROBABILITY = 0.95
        /** How many chord changes another key offset must follow before switching to it */
        private const val SWITCH_CHANGES = 3
        /** The least seconds of sound another key offset must be likeliest before switching to it */
        private const val MIN_SWITCH_SECONDS = 2.0
        /** How much better, on average (a correlation), another key offset's best match must be than the followed one's to switch to it */
        private const val MIN_SWITCH_GAIN = 0.05
        /** Seconds of sound after a tap in which a key offset that's likely enough is switched to without chord changes */
        private const val TAP_TRUST_SECONDS = 5.0
        /** How many seconds of sound a key offset must be likeliest for after a tap before switching to it */
        private const val TAP_SWITCH_SECONDS = 1.0
        /** The average seconds of playing between key changes (a capo moving), which sets how likely one is each frame */
        private const val KEY_CHANGE_SECONDS = 600.0
        /** The most a key's best chord falling short of the best in any key counts against it in a frame (a correlation) */
        private const val FILLER_GAP = 0.15
        /** How much less likely, as a log, every other key offset is when calibrating on this tab found one */
        private const val KNOWN_KEY_PRIOR = 3.0

        /** How many chords either side of a chord tapped near the belief is spread over */
        private const val NEAR_CHORDS = 2
        /** How many chords either side of the chord scrolled to the reading line the belief is spread over */
        private const val SCROLLED_CHORDS = 4
        /** The longest, in seconds of sound, to wait after a tap for the tapped chord while the last one still rings */
        private const val TAP_GRACE_SECONDS = 2.0

        /** The time constant, in seconds, chroma is averaged over while the chord stays the same */
        private const val SMOOTH_SECONDS = 0.3
        /** A frame correlating less than this with the average is a new chord, so the average starts again */
        private const val CHANGE_CORRELATION = 0.6
        /** After a tap, sound correlating at least this with what was heard at the tap is that chord still ringing */
        private const val RINGING_CORRELATION = 0.75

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

        /** How much a chord with the same notes but the wrong bass counts against it, as a correlation it falls short by */
        private const val BASS_GAP = 0.05
        /** C0, in Hz, from which [pitchClassOf] counts half steps */
        private const val C0_HZ = 16.351597831287414

        /** The pitch class (C = 0) of the note nearest [hz] */
        internal fun pitchClassOf(hz: Double): Int = ((12 * log2(hz / C0_HZ)).roundToInt() % 12 + 12) % 12

        /** [values] with its mean removed, at unit length, written to [into]; null if it's flat (silence) */
        internal fun centred(values: DoubleArray, into: DoubleArray): DoubleArray? {
            val mean = values.average()
            var length = 0.0
            for (p in 0 until 12) {
                into[p] = values[p] - mean
                length += into[p] * into[p]
            }
            if (length == 0.0) return null
            val scale = 1 / sqrt(length)
            for (p in 0 until 12) into[p] *= scale
            return into
        }

        /** The dot product of two 12-bin vectors */
        private fun dot(a: DoubleArray, b: DoubleArray): Double {
            var sum = 0.0
            for (p in 0 until 12) sum += a[p] * b[p]
            return sum
        }
    }
}
