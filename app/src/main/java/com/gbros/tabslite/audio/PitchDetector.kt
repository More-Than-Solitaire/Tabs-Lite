package com.gbros.tabslite.audio

import kotlin.math.max
import kotlin.math.min
import kotlin.math.sqrt

/**
 * Detects the fundamental frequency of a block of audio using the McLeod Pitch Method (McLeod and
 * Wyvill, "A smarter way to find pitch", 2005). The normalized square difference function is
 * computed with an FFT-based autocorrelation, so a 4096-sample window costs two FFTs.
 *
 * Not thread safe: buffers are reused between calls.
 *
 * @param sampleRate Sample rate of the audio passed to [detect]
 * @param windowSize Number of samples analyzed per call. Must be a power of two, and at least two
 * periods of the lowest frequency you want to detect.
 * @param minHz Lowest frequency to report
 * @param maxHz Highest frequency to report
 * @param minRms Blocks quieter than this (on a -1..1 scale) are treated as silence
 */
class PitchDetector(
    val sampleRate: Int,
    val windowSize: Int,
    private val minHz: Double = 25.0,
    private val maxHz: Double = 2100.0,
    private val minRms: Double = DEFAULT_MIN_RMS,
) {
    /**
     * A detected pitch
     *
     * @param hz The fundamental frequency
     * @param clarity How periodic the signal is, from 0 (noise) to 1 (a pure periodic tone)
     * @param rms The loudness of the analyzed block
     */
    data class Result(val hz: Double, val clarity: Double, val rms: Double)

    private val fft = Fft(windowSize * 2)
    private val re = DoubleArray(windowSize * 2)
    private val im = DoubleArray(windowSize * 2)
    private val nsdf = DoubleArray(windowSize / 2)
    private val window = DoubleArray(windowSize)

    /**
     * Find the pitch of the [windowSize] samples starting at [offset]
     *
     * @return The detected pitch, or null if the block is silent or not periodic enough
     */
    fun detect(samples: FloatArray, offset: Int = 0): Result? {
        require(samples.size - offset >= windowSize) { "Need $windowSize samples, got ${samples.size - offset}" }

        // remove DC offset and measure loudness
        var mean = 0.0
        for (i in 0 until windowSize) mean += samples[offset + i]
        mean /= windowSize
        var sumSquares = 0.0
        for (i in 0 until windowSize) {
            val v = samples[offset + i] - mean
            window[i] = v
            sumSquares += v * v
        }
        val rms = sqrt(sumSquares / windowSize)
        if (rms < minRms) return null

        // autocorrelation r(tau) via FFT of the zero-padded window
        for (i in 0 until windowSize) {
            re[i] = window[i]
            im[i] = 0.0
        }
        for (i in windowSize until re.size) {
            re[i] = 0.0
            im[i] = 0.0
        }
        fft.transform(re, im)
        for (i in re.indices) {
            re[i] = re[i] * re[i] + im[i] * im[i]
            im[i] = 0.0
        }
        fft.transform(re, im, inverse = true)

        // nsdf(tau) = 2 r(tau) / m(tau), m(tau) = sum of squares of both overlapping parts
        val maxTau = min(nsdf.size - 1, (sampleRate / minHz).toInt())
        val minTau = max(2, (sampleRate / maxHz).toInt())
        var m = 2.0 * sumSquares
        for (tau in 0..maxTau) {
            if (tau > 0) {
                val a = window[tau - 1]
                val b = window[windowSize - tau]
                m -= a * a + b * b
            }
            nsdf[tau] = if (m > 1e-12) 2.0 * re[tau] / m else 0.0
        }

        // collect the highest point between each positive-going and negative-going zero crossing
        val peakTaus = ArrayList<Int>(16)
        var tau = 1
        while (tau < maxTau && nsdf[tau] > 0) tau++ // skip the zero-lag lobe
        var bestInRegion = -1
        while (tau < maxTau) {
            if (nsdf[tau] > 0) {
                if (bestInRegion < 0 || nsdf[tau] > nsdf[bestInRegion]) bestInRegion = tau
            } else if (bestInRegion >= 0) {
                peakTaus.add(bestInRegion)
                bestInRegion = -1
            }
            tau++
        }
        if (bestInRegion >= 0 && bestInRegion < maxTau) peakTaus.add(bestInRegion)
        peakTaus.removeAll { it < minTau }
        if (peakTaus.isEmpty()) return null

        // choose the first peak that's nearly as high as the highest one, which avoids picking a
        // multiple of the true period (an octave error)
        val highest = peakTaus.maxOf { nsdf[it] }
        val threshold = PEAK_THRESHOLD * highest
        val chosen = peakTaus.first { nsdf[it] >= threshold }

        // refine the peak position with parabolic interpolation
        val (refinedTau, refinedValue) = interpolate(chosen)
        if (refinedTau <= 0) return null
        val hz = sampleRate / refinedTau
        if (hz < minHz || hz > maxHz) return null
        return Result(hz = hz, clarity = refinedValue.coerceIn(0.0, 1.0), rms = rms)
    }

    private fun interpolate(tau: Int): Pair<Double, Double> {
        if (tau <= 0 || tau >= nsdf.size - 1) return Pair(tau.toDouble(), nsdf[tau])
        val left = nsdf[tau - 1]
        val center = nsdf[tau]
        val right = nsdf[tau + 1]
        val denominator = left - 2 * center + right
        if (denominator == 0.0) return Pair(tau.toDouble(), center)
        val shift = 0.5 * (left - right) / denominator
        val value = center - 0.25 * (left - right) * shift
        return Pair(tau + shift, value)
    }

    companion object {
        /**
         * About -54 dBFS. Quieter blocks are treated as silence.
         */
        const val DEFAULT_MIN_RMS = 0.002

        private const val PEAK_THRESHOLD = 0.9
    }
}
