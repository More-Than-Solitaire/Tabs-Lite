package com.gbros.tabslite.audio

import kotlinx.coroutines.channels.BufferOverflow
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.buffer
import kotlinx.coroutines.flow.callbackFlow

/**
 * Receives what a [MicrophoneBridge] records
 */
interface AudioSamplesListener {
    /**
     * @param samples mono samples (-1 to 1), as many as the microphone delivered at once
     */
    fun onSamples(samples: FloatArray)

    /**
     * Recording stopped because of [message]
     */
    fun onError(message: String)
}

/**
 * The platform's microphone, as callbacks Swift can implement (AVAudioEngine on iOS)
 */
interface MicrophoneBridge {
    /** The rate the microphone records at, in Hz. Known once [start] has succeeded. */
    val sampleRate: Int

    /**
     * Start recording, sending samples to [listener] until [stop] with it. A listener started while another is
     * still recording replaces it: the earlier one gets no more samples, and its [stop], which can come after this
     * start (a flow's `awaitClose` can run after the next collector has started), leaves recording on.
     *
     * @return false if the microphone couldn't be started (for example without permission)
     */
    fun start(listener: AudioSamplesListener): Boolean

    /**
     * Stop recording for [listener], if it's still the one recording
     */
    fun stop(listener: AudioSamplesListener)
}

/**
 * [AudioInput] over [MicrophoneBridge]: the samples, in whatever chunks the platform records them, as
 * overlapping windows like the Android app's `MicrophoneAudioInput` makes
 */
class BridgedAudioInput(private val bridge: MicrophoneBridge) : AudioInput {
    override val sampleRate: Int get() = bridge.sampleRate

    override fun windows(windowSize: Int, hopSize: Int): Flow<FloatArray> = callbackFlow {
        val windows = SlidingWindows(windowSize, hopSize) { trySend(it) }
        val listener = object : AudioSamplesListener {
            override fun onSamples(samples: FloatArray) = windows.add(samples)

            override fun onError(message: String) {
                close(IllegalStateException(message))
            }
        }
        val started = bridge.start(listener)
        if (!started) close(IllegalStateException("Couldn't start the microphone"))
        awaitClose { bridge.stop(listener) }
    }.buffer(capacity = 4, onBufferOverflow = BufferOverflow.DROP_OLDEST)
}

/**
 * Turns a stream of samples into windows of [windowSize], each [hopSize] samples after the last
 */
internal class SlidingWindows(private val windowSize: Int, private val hopSize: Int, private val emit: (FloatArray) -> Unit) {
    private val window = FloatArray(windowSize)
    private val hop = FloatArray(hopSize)
    private var filled = 0

    init {
        require(hopSize in 1..windowSize) { "The hop must be 1 to $windowSize samples" }
    }

    fun add(samples: FloatArray) {
        var read = 0
        while (read < samples.size) {
            val count = minOf(hopSize - filled, samples.size - read)
            samples.copyInto(hop, filled, read, read + count)
            filled += count
            read += count
            if (filled == hopSize) {
                window.copyInto(window, 0, hopSize, windowSize)
                hop.copyInto(window, windowSize - hopSize)
                emit(window.copyOf())
                filled = 0
            }
        }
    }
}
