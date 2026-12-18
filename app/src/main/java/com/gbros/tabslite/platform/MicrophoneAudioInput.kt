package com.gbros.tabslite.platform

import com.gbros.tabslite.audio.AudioInput
import android.Manifest
import android.content.Context
import android.media.AudioFormat
import android.media.AudioManager
import android.media.AudioRecord
import android.media.MediaRecorder
import androidx.annotation.RequiresPermission
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.channels.BufferOverflow
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.FlowCollector
import kotlinx.coroutines.flow.buffer
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.isActive
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

/**
 * [AudioInput] from the device microphone, through [AudioRecord]
 */
class MicrophoneAudioInput(context: Context) : AudioInput {
    private val audioManager = context.applicationContext.getSystemService(AudioManager::class.java)

    /**
     * The sample rate audio is captured at
     */
    override val sampleRate: Int = pickSampleRate()

    /**
     * Emits a sliding window of the most recent [windowSize] samples every [hopSize] new samples.
     * Recording starts when the flow is collected and stops when collection is cancelled. A new
     * recording waits until the last one (of any instance) has released the microphone: stopping
     * only cancels the collection, and the old [AudioRecord] is released on its own thread once its
     * blocking read returns, while Android 7-9 can't start a second capture while one is active.
     * If the collector falls behind, the oldest windows are dropped, so it always gets recent audio.
     *
     * @throws IllegalStateException (from the flow) if the microphone can't be opened
     */
    @RequiresPermission(Manifest.permission.RECORD_AUDIO) // the UI checks it before listening; without it AudioRecord fails to initialize
    override fun windows(windowSize: Int, hopSize: Int): Flow<FloatArray> = flow {
        recording.withLock { record(windowSize, hopSize) }
    }.flowOn(Dispatchers.IO).buffer(capacity = WINDOW_BUFFER, onBufferOverflow = BufferOverflow.DROP_OLDEST)

    @RequiresPermission(Manifest.permission.RECORD_AUDIO)
    private suspend fun FlowCollector<FloatArray>.record(windowSize: Int, hopSize: Int) {
        val minBuffer = AudioRecord.getMinBufferSize(sampleRate, AudioFormat.CHANNEL_IN_MONO, AudioFormat.ENCODING_PCM_FLOAT)
        check(minBuffer > 0) { "Unsupported audio format" }
        val record = AudioRecord(
            audioSource(),
            sampleRate,
            AudioFormat.CHANNEL_IN_MONO,
            AudioFormat.ENCODING_PCM_FLOAT,
            maxOf(minBuffer, hopSize * 4 * Float.SIZE_BYTES)
        )
        try {
            check(record.state == AudioRecord.STATE_INITIALIZED) { "Couldn't initialize the microphone" }
            record.startRecording()
            check(record.recordingState == AudioRecord.RECORDSTATE_RECORDING) { "Couldn't start recording" }

            val window = FloatArray(windowSize)
            val hop = FloatArray(hopSize)
            while (currentCoroutineContext().isActive) {
                var read = 0
                while (read < hopSize) {
                    val n = record.read(hop, read, hopSize - read, AudioRecord.READ_BLOCKING)
                    check(n >= 0) { "Microphone read failed ($n)" }
                    read += n
                }
                System.arraycopy(window, hopSize, window, 0, windowSize - hopSize)
                System.arraycopy(hop, 0, window, windowSize - hopSize, hopSize)
                emit(window.copyOf())
            }
        } finally {
            if (record.state == AudioRecord.STATE_INITIALIZED) {
                try { record.stop() } catch (_: IllegalStateException) { }
            }
            record.release()
        }
    }

    /**
     * Prefer the unprocessed source (no noise suppression or automatic gain, which distort pitch
     * detection); fall back to voice recognition, which is lightly processed on most devices
     */
    private fun audioSource(): Int {
        val supportsUnprocessed = audioManager?.getProperty(AudioManager.PROPERTY_SUPPORT_AUDIO_SOURCE_UNPROCESSED) == "true"
        return if (supportsUnprocessed) MediaRecorder.AudioSource.UNPROCESSED else MediaRecorder.AudioSource.VOICE_RECOGNITION
    }

    private fun pickSampleRate(): Int {
        val native = audioManager?.getProperty(AudioManager.PROPERTY_OUTPUT_SAMPLE_RATE)?.toIntOrNull()
        return listOfNotNull(native, 48000, 44100).firstOrNull { rate ->
            rate in 22050..96000 && AudioRecord.getMinBufferSize(rate, AudioFormat.CHANNEL_IN_MONO, AudioFormat.ENCODING_PCM_FLOAT) > 0
        } ?: 44100
    }

    private companion object {
        /**
         * Held for as long as a recording is open, by every instance: the tuner and the tab screen
         * each have their own
         */
        val recording = Mutex()

        /**
         * Windows kept for a collector that falls behind, like the iOS app's `BridgedAudioInput`
         */
        const val WINDOW_BUFFER = 4
    }
}
