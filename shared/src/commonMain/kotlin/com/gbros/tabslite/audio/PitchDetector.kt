package com.gbros.tabslite.audio

import kotlin.math.max
import kotlin.math.min
import kotlin.math.sqrt

/**
 * McLeod Pitch Method (McLeod and Wyvill, 2005). Not thread safe: buffers are reused between calls.
 * [windowSize] must be a power of two, and at least two periods of the lowest frequency to detect.
 */
class PitchDetector(
    /** The sample rate of the audio passed to [detect], in Hz */
    val sampleRate: Int,
    /** How many samples each call to [detect] analyzes */
    val windowSize: Int,
    /** The lowest frequency reported, in Hz */
    private val minHz: Double = 25.0,
    /** The highest frequency reported, in Hz */
    private val maxHz: Double = 2100.0,
    /** Blocks with a lower RMS level than this are treated as silence */
    private val minRms: Double = DEFAULT_MIN_RMS,
) {
    /** [clarity] is from 0 (noise) to 1 (a pure periodic tone). */
    data class Result(
        /** The fundamental frequency, in Hz */
        val hz: Double,
        /** How periodic the block is */
        val clarity: Double,
        /** The block's RMS level, with samples on a -1..1 scale */
        val rms: Double,
    )

    /** Twice [windowSize], so the autocorrelation of the zero-padded window doesn't wrap around */
    private val fft = Fft(windowSize * 2)
    /** The real parts the FFT works on */
    private val re = DoubleArray(windowSize * 2)
    /** The imaginary parts the FFT works on */
    private val im = DoubleArray(windowSize * 2)
    /** The normalized square difference function, by lag in samples */
    private val nsdf = DoubleArray(windowSize / 2)
    /** The block with its mean removed */
    private val window = DoubleArray(windowSize)

    /** Null if the block is silent or not periodic enough */
    fun detect(samples: FloatArray, offset: Int = 0): Result? {
        require(samples.size - offset >= windowSize) { "Need $windowSize samples, got ${samples.size - offset}" }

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

        val (refinedTau, refinedValue) = interpolate(chosen)
        if (refinedTau <= 0) return null
        val hz = sampleRate / refinedTau
        if (hz < minHz || hz > maxHz) return null
        return Result(hz = hz, clarity = refinedValue.coerceIn(0.0, 1.0), rms = rms)
    }

    /** The lag and value of the [nsdf] peak at [tau], refined by parabolic interpolation */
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
        /** About -54 dBFS */
        const val DEFAULT_MIN_RMS = 0.002

        /** The first peak at least this fraction of the highest one is chosen */
        private const val PEAK_THRESHOLD = 0.9
    }
}
