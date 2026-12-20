@file:OptIn(ExperimentalAtomicApi::class)

package com.gbros.tabslite.audio

import com.gbros.tabslite.data.chord.ChordSequence
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.distinctUntilChangedBy
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.map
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
    /** Records what's heard frame by frame, for a [ChordFollowRecording], or null */
    private val frameRecorder: ChordFollowFrameRecorder? = null,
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
        // recorded sessions also work each frame out down to the floor, in a second extractor so following's frames
        // (whose noise floor and flux only learn from frames above the calibration's threshold) stay exactly as they are
        val floorRms = frameRecorder?.let { ChordFollowRecording.FLOOR_RMS }
        heardFrames(audioInput, calibration.minRms, floorRms).collect { (frame, timeMs, ungated) ->
            pendingSeek.exchange(null)?.let { (index, precision) ->
                follower.seek(index, precision)
                frameRecorder?.seek(timeMs, index, precision)
            }
            val visible = lastVisible.load()
            follower.lastVisibleEventIndex = visible.takeIf { it >= 0 }
            frameRecorder?.lastVisible(timeMs, visible)
            val started = TimeSource.Monotonic.markNow()
            val state = follower.process(frame, timeMs)
            val processingMs = started.elapsedNow().toDouble(DurationUnit.MILLISECONDS)
            recorder?.add(frame, timeMs, state, follower.lastFrameUse, processingMs)
            frameRecorder?.add(ungated ?: frame, timeMs, state.eventIndex)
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
        fun chromaFrames(audioInput: AudioInput, minRms: Double): Flow<Pair<ChromaFrame, Long>> =
            heardFrames(audioInput, minRms, null).map { it.frame to it.timeMs }

        /**
         * As [chromaFrames], each also worked out down to [floorRms] by a second extractor when it isn't null, for
         * recordings
         */
        internal fun heardFrames(audioInput: AudioInput, minRms: Double, floorRms: Double?): Flow<HeardFrame> = flow {
            // the sample rate is only known once recording has started, so the extractors are made with the first window
            var extractor: ChromaExtractor? = null
            var floorExtractor: ChromaExtractor? = null
            var sampleRate = 0
            // time is counted in samples heard, so pauses in delivery don't look like the player stopping
            var samplesHeard = 0L
            audioInput.windows(ChromaExtractor.DEFAULT_WINDOW_SIZE, HOP_SIZE).collect { window ->
                val chroma = extractor
                    ?: ChromaExtractor(audioInput.sampleRate.also { sampleRate = it }, minRms = minRms).also { extractor = it }
                val ungated = floorRms?.let { floor ->
                    (floorExtractor ?: ChromaExtractor(sampleRate, minRms = floor).also { floorExtractor = it }).process(window)
                }
                samplesHeard += HOP_SIZE
                emit(HeardFrame(chroma.process(window), samplesHeard * 1000 / sampleRate, ungated))
            }
        }
    }

    /** A frame heard at [timeMs] (ms since listening started), and the same worked out down to the floor, if asked for */
    internal data class HeardFrame(
        /** As following hears it, quieter than the calibration's threshold being silent */
        val frame: ChromaFrame,
        /** When, in ms */
        val timeMs: Long,
        /** Worked out down to the recording floor, or null if not recording */
        val ungated: ChromaFrame?,
    )
}
