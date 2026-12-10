@file:OptIn(ExperimentalAtomicApi::class)

package com.gbros.tabslite.audio

import android.Manifest
import androidx.annotation.RequiresPermission
import com.gbros.tabslite.data.chord.ChordSequence
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.distinctUntilChangedBy
import kotlinx.coroutines.flow.flow
import kotlin.concurrent.atomics.AtomicReference
import kotlin.concurrent.atomics.ExperimentalAtomicApi

/**
 * Listens to the microphone and follows the player through [sequence]. Audio is analyzed in
 * memory as it arrives; nothing is recorded or saved.
 *
 * @param capo The tab's capo fret, the most likely offset between written and played chords
 * @param startIndex Where in [sequence] the player is starting
 */
class ChordFollowListener(
    private val audioInput: AudioInput,
    private val sequence: ChordSequence,
    private val capo: Int,
    private val startIndex: Int,
) {
    private val pendingSeek = AtomicReference<Int?>(null)

    /**
     * Move the follower to [eventIndex], e.g. because the player scrolled the tab by hand
     */
    fun seek(eventIndex: Int) = pendingSeek.store(eventIndex)

    /**
     * Where the player is, updated each time the position or status changes. Listening starts when
     * the flow is collected and stops when collection is cancelled.
     *
     * @throws IllegalStateException (from the flow) if the microphone can't be opened
     */
    @RequiresPermission(Manifest.permission.RECORD_AUDIO)
    fun states(): Flow<ChordFollowState> = flow {
        val extractor = ChromaExtractor(audioInput.sampleRate)
        val follower = ChordFollower(sequence, capo, startIndex)
        emit(follower.state)
        // time is counted in samples heard, so pauses in delivery don't look like the player stopping
        var samplesHeard = 0L
        audioInput.windows(extractor.windowSize, HOP_SIZE).collect { window ->
            pendingSeek.exchange(null)?.let { follower.seek(it) }
            samplesHeard += HOP_SIZE
            emit(follower.process(extractor.process(window), samplesHeard * 1000 / audioInput.sampleRate))
        }
    }.distinctUntilChangedBy { Triple(it.eventIndex, it.status, it.keyOffset) }

    companion object {
        /** About 23 updates a second at 48 kHz */
        private const val HOP_SIZE = 2048
    }
}
