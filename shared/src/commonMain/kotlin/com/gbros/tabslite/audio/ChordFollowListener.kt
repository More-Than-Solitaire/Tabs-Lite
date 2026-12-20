@file:OptIn(ExperimentalAtomicApi::class)

package com.gbros.tabslite.audio

import com.gbros.tabslite.data.chord.ChordSequence
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.distinctUntilChangedBy
import kotlinx.coroutines.flow.flow
import kotlin.concurrent.atomics.AtomicInt
import kotlin.concurrent.atomics.AtomicReference
import kotlin.concurrent.atomics.ExperimentalAtomicApi
import kotlin.time.DurationUnit
import kotlin.time.TimeSource

/** [capo] is the tab's capo fret, the most likely offset between written and played chords. */
class ChordFollowListener(
    /** The microphone */
    private val audioInput: AudioInput,
    /** The tab's chords, in order */
    private val sequence: ChordSequence,
    /** The tab's capo fret */
    private val capo: Int,
    /** Where in [sequence] the player starts */
    private val startIndex: Int,
    /** How to read the audio */
    private val calibration: ChordFollowCalibration = ChordFollowCalibration.DEFAULT,
    /** The key offset, if calibrating on this tab found it */
    private val knownKeyOffset: Int? = null,
    /** Summarizes how following goes, for a session report, or null */
    private val recorder: ChordFollowSessionRecorder? = null,
) {
    /** The event index and precision from [seek] not yet applied, or null */
    private val pendingSeek = AtomicReference<Pair<Int, SeekPrecision>?>(null)

    /** Moves the follower to [eventIndex] when the next audio window arrives, as [ChordFollower.seek] does */
    fun seek(eventIndex: Int, precision: SeekPrecision) = pendingSeek.store(eventIndex to precision)

    /** The last chord on screen for [ChordFollower.lastVisibleEventIndex], or -1 if unknown */
    private val lastVisible = AtomicInt(-1)

    /** Tells the follower the last chord on the player's screen (null if unknown), so it doesn't move past it */
    fun setLastVisible(eventIndex: Int?) = lastVisible.store(eventIndex ?: -1)

    /** Throws (from the flow) if the microphone can't be opened. */
    fun states(): Flow<ChordFollowState> = flow {
        val follower = ChordFollower(sequence, capo, startIndex, calibration, knownKeyOffset)
        recorder?.diagnostics = follower.diagnostics
        emit(follower.state)
        chromaFrames(audioInput, calibration.minRms).collect { (frame, timeMs) ->
            pendingSeek.exchange(null)?.let { (index, precision) -> follower.seek(index, precision) }
            follower.lastVisibleEventIndex = lastVisible.load().takeIf { it >= 0 }
            val started = TimeSource.Monotonic.markNow()
            val state = follower.process(frame, timeMs)
            val processingMs = started.elapsedNow().toDouble(DurationUnit.MILLISECONDS)
            recorder?.add(frame, timeMs, state, follower.lastFrameUse, processingMs)
            emit(state)
        }
    }.distinctUntilChangedBy { listOf(it.eventIndex, it.status, it.keyOffset, it.struggling) }

    companion object {
        /** About 23 updates a second at 48 kHz */
        private const val HOP_SIZE = 2048

        /**
         * What the microphone hears, each with when it was heard in ms since recording started; blocks quieter than
         * [minRms] are silent. Throws (from the flow) if the microphone can't be opened.
         */
        fun chromaFrames(audioInput: AudioInput, minRms: Double): Flow<Pair<ChromaFrame, Long>> = flow {
            // the sample rate is only known once recording has started, so the extractor is made with the first window
            var extractor: ChromaExtractor? = null
            var sampleRate = 0
            // time is counted in samples heard, so pauses in delivery don't look like the player stopping
            var samplesHeard = 0L
            audioInput.windows(ChromaExtractor.DEFAULT_WINDOW_SIZE, HOP_SIZE).collect { window ->
                val chroma = extractor
                    ?: ChromaExtractor(audioInput.sampleRate.also { sampleRate = it }, minRms = minRms).also { extractor = it }
                samplesHeard += HOP_SIZE
                emit(chroma.process(window) to samplesHeard * 1000 / sampleRate)
            }
        }
    }
}
