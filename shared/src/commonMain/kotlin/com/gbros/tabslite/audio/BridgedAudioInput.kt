package com.gbros.tabslite.audio

import kotlinx.coroutines.channels.BufferOverflow
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.buffer
import kotlinx.coroutines.flow.callbackFlow

/** Receives what a [MicrophoneBridge] records */
interface AudioSamplesListener {
    /** Mono [samples] (-1 to 1), as many as the microphone delivered at once */
    fun onSamples(samples: FloatArray)

    /** Recording stopped because of [message] */
    fun onError(message: String)
}

/** The platform's microphone, as callbacks Swift can implement (AVAudioEngine on iOS) */
interface MicrophoneBridge {
    /** In Hz. Known once [start] has succeeded. */
    val sampleRate: Int

    /**
     * Replaces a listener that's still recording, whose [stop] then leaves recording on: a flow's
     * `awaitClose` can run after the next collector has started. False if it couldn't start.
     */
    fun start(listener: AudioSamplesListener): Boolean

    /** Only if [listener] is still the one recording */
    fun stop(listener: AudioSamplesListener)
}

/** [AudioInput] over a [MicrophoneBridge]: the samples, in whatever chunks they arrive, as sliding windows */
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

/** Turns a stream of samples into windows of [windowSize] samples, each [hopSize] samples after the last */
internal class SlidingWindows(
    /** How many samples each window holds */
    private val windowSize: Int,
    /** How many new samples come between one window and the next */
    private val hopSize: Int,
    /** Gets each window, a copy it can keep */
    private val emit: (FloatArray) -> Unit,
) {
    /** The most recent [windowSize] samples */
    private val window = FloatArray(windowSize)
    /** The samples since the last window was emitted */
    private val hop = FloatArray(hopSize)
    /** How many of [hop]'s samples are filled */
    private var filled = 0

    init {
        require(hopSize in 1..windowSize) { "The hop must be 1 to $windowSize samples" }
    }

    /** Adds [samples], emitting a window each time [hopSize] more have arrived */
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
