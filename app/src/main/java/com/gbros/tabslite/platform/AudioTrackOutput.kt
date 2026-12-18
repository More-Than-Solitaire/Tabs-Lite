package com.gbros.tabslite.platform

import android.media.AudioAttributes
import android.media.AudioFormat
import android.media.AudioTrack
import com.gbros.tabslite.audio.AudioOutput

/**
 * Plays the tuner's reference tones with an [AudioTrack]
 */
class AudioTrackOutput : AudioOutput {
    /** The tone playing (or played last), or null after [stop] */
    private var track: AudioTrack? = null

    // synchronized: ReferenceTonePlayer plays off the main thread, and stops on it when the screen closes
    @Synchronized
    override fun play(samples: FloatArray, sampleRate: Int) {
        stop()
        val newTrack = AudioTrack.Builder()
            .setAudioAttributes(
                AudioAttributes.Builder()
                    .setUsage(AudioAttributes.USAGE_MEDIA)
                    .setContentType(AudioAttributes.CONTENT_TYPE_MUSIC)
                    .build()
            )
            .setAudioFormat(
                AudioFormat.Builder()
                    .setEncoding(AudioFormat.ENCODING_PCM_FLOAT)
                    .setSampleRate(sampleRate)
                    .setChannelMask(AudioFormat.CHANNEL_OUT_MONO)
                    .build()
            )
            .setTransferMode(AudioTrack.MODE_STATIC)
            .setBufferSizeInBytes(samples.size * Float.SIZE_BYTES)
            .build()
        newTrack.write(samples, 0, samples.size, AudioTrack.WRITE_BLOCKING)
        newTrack.play()
        track = newTrack
    }

    @Synchronized
    override fun stop() {
        track?.let {
            try {
                it.stop()
            } catch (_: IllegalStateException) {
            }
            it.release()
        }
        track = null
    }
}
