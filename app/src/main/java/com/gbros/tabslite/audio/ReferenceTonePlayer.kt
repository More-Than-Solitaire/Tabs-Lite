package com.gbros.tabslite.audio

import android.media.AudioAttributes
import android.media.AudioFormat
import android.media.AudioTrack
import android.util.Log
import com.gbros.tabslite.utilities.TAG
import kotlin.math.PI
import kotlin.math.exp
import kotlin.math.min
import kotlin.math.sin

/**
 * Plays a short plucked-string tone at an exact frequency, so the user can tune by ear. The tone
 * is built from decaying harmonics (rather than a Karplus-Strong delay line) so its pitch is exact.
 */
class ReferenceTonePlayer(private val sampleRate: Int = 44100) {
    private var track: AudioTrack? = null

    /**
     * Play a tone, stopping any tone that's already playing
     */
    fun play(hz: Double, durationMs: Int = DURATION_MS) {
        stop()
        try {
            val samples = synthesize(hz, durationMs)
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
        } catch (ex: Exception) {
            Log.w(TAG, "Couldn't play reference tone: ${ex.message}", ex)
        }
    }

    fun stop() {
        track?.let {
            try {
                it.stop()
            } catch (_: IllegalStateException) {
            }
            it.release()
        }
        track = null
    }

    private fun synthesize(hz: Double, durationMs: Int): FloatArray {
        val count = sampleRate * durationMs / 1000
        val attack = sampleRate * 5 / 1000
        val release = sampleRate * 80 / 1000
        val nyquist = sampleRate / 2.0
        val out = FloatArray(count)
        for (harmonic in 1..HARMONIC_AMPLITUDES.size) {
            val f = hz * harmonic
            if (f >= nyquist) break
            val amplitude = HARMONIC_AMPLITUDES[harmonic - 1]
            val decayPerSample = (1.2 + harmonic * 0.9) / sampleRate // higher harmonics fade faster
            val step = 2.0 * PI * f / sampleRate
            for (i in 0 until count) {
                out[i] += (amplitude * exp(-decayPerSample * i) * sin(step * i)).toFloat()
            }
        }
        for (i in 0 until count) {
            val envelope = min(1.0, i.toDouble() / attack) * min(1.0, (count - i).toDouble() / release)
            out[i] = (out[i] * envelope * GAIN).toFloat()
        }
        return out
    }

    private companion object {
        const val DURATION_MS = 2500
        const val GAIN = 0.45
        val HARMONIC_AMPLITUDES = doubleArrayOf(1.0, 0.6, 0.4, 0.25, 0.18, 0.12, 0.08, 0.05)
    }
}
