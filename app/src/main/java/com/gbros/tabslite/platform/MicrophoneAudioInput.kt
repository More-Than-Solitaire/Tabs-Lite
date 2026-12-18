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
    /** For the device's audio properties; null if there's no audio service */
    private val audioManager = context.applicationContext.getSystemService(AudioManager::class.java)

    /**
     * The sample rate audio is captured at
     */
    override val sampleRate: Int = pickSampleRate()

    /**
     * Records while collected; a new recording waits until the last one (of any instance) has released the
     * microphone. Drops the oldest windows if the collector falls behind; throws IllegalStateException if it can't open.
     */
    @RequiresPermission(Manifest.permission.RECORD_AUDIO) // the UI checks it before listening; without it AudioRecord fails to initialize
    override fun windows(windowSize: Int, hopSize: Int): Flow<FloatArray> = flow {
        recording.withLock { record(windowSize, hopSize) }
    }.flowOn(Dispatchers.IO).buffer(capacity = WINDOW_BUFFER, onBufferOverflow = BufferOverflow.DROP_OLDEST)

    /** Records from the microphone, emitting a window of [windowSize] samples every [hopSize] new ones until cancelled */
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
     * The unprocessed source where it's supported (no noise suppression or automatic gain, which distort pitch
     * detection), else voice recognition
     */
    private fun audioSource(): Int {
        val supportsUnprocessed = audioManager?.getProperty(AudioManager.PROPERTY_SUPPORT_AUDIO_SOURCE_UNPROCESSED) == "true"
        return if (supportsUnprocessed) MediaRecorder.AudioSource.UNPROCESSED else MediaRecorder.AudioSource.VOICE_RECOGNITION
    }

    /** The device's output sample rate, else 48000 or 44100 Hz, if it's in 22050 to 96000 and can be recorded; else 44100 */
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
