@file:OptIn(ExperimentalAtomicApi::class)

package com.gbros.tabslite.audio

import com.gbros.tabslite.data.chord.ChordSequence
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.distinctUntilChangedBy
import kotlinx.coroutines.flow.flow
import kotlin.concurrent.atomics.AtomicReference
import kotlin.concurrent.atomics.ExperimentalAtomicApi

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
) {
    /** The event index from [seek] not yet applied, or null */
    private val pendingSeek = AtomicReference<Int?>(null)

    /** Moves the follower to [eventIndex] when the next audio window arrives */
    fun seek(eventIndex: Int) = pendingSeek.store(eventIndex)

    /** Throws (from the flow) if the microphone can't be opened. */
    fun states(): Flow<ChordFollowState> = flow {
        val follower = ChordFollower(sequence, capo, startIndex)
        emit(follower.state)
        // the sample rate is only known once recording has started, so the extractor is made with the first window
        var extractor: ChromaExtractor? = null
        var sampleRate = 0
        // time is counted in samples heard, so pauses in delivery don't look like the player stopping
        var samplesHeard = 0L
        audioInput.windows(ChromaExtractor.DEFAULT_WINDOW_SIZE, HOP_SIZE).collect { window ->
            val chroma = extractor ?: ChromaExtractor(audioInput.sampleRate.also { sampleRate = it }).also { extractor = it }
            pendingSeek.exchange(null)?.let { follower.seek(it) }
            samplesHeard += HOP_SIZE
            emit(follower.process(chroma.process(window), samplesHeard * 1000 / sampleRate))
        }
    }.distinctUntilChangedBy { Triple(it.eventIndex, it.status, it.keyOffset) }

    companion object {
        /** About 23 updates a second at 48 kHz */
        private const val HOP_SIZE = 2048
    }
}
