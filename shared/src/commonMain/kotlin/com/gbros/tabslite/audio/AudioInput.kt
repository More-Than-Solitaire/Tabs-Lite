package com.gbros.tabslite.audio

import kotlinx.coroutines.flow.Flow

/**
 * The UI asks for the microphone permission and only starts listening once it's granted, so
 * implementations don't ask; without it, [windows] fails.
 */
interface AudioInput {
    /** Only read it once [windows] has emitted: on iOS the rate is only known once recording has started. */
    val sampleRate: Int

    /** @throws Exception (from the flow) if the microphone can't be opened */
    fun windows(windowSize: Int, hopSize: Int): Flow<FloatArray>
}
