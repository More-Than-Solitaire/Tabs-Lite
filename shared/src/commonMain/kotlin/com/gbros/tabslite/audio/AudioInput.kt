package com.gbros.tabslite.audio

import kotlinx.coroutines.flow.Flow

/**
 * Mono audio from the microphone, for the tuner and chord following. Audio is only held in memory
 * long enough to analyze it; nothing is recorded or saved.
 *
 * The UI asks for the microphone permission and only starts listening once it's granted, so
 * implementations don't ask; without it, [windows] fails.
 */
interface AudioInput {
    /**
     * The sample rate audio is captured at. Only read it once [windows] has emitted: on iOS the
     * rate is only known once recording has started.
     */
    val sampleRate: Int

    /**
     * Emits a sliding window of the most recent [windowSize] samples every [hopSize] new samples.
     * Recording starts when the flow is collected and stops when collection is cancelled.
     *
     * @throws Exception (from the flow) if the microphone can't be opened
     */
    fun windows(windowSize: Int, hopSize: Int): Flow<FloatArray>
}
