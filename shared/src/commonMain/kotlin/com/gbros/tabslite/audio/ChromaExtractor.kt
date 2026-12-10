package com.gbros.tabslite.audio

import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.ln
import kotlin.math.log2
import kotlin.math.roundToInt
import kotlin.math.sqrt

/**
 * What [ChromaExtractor] hears in one block of audio
 *
 * @param chroma How strongly each pitch class (C = 0 … B = 11) sounds, scaled to unit length. All
 * zeros for silence.
 * @param rms The loudness of the block on a -1..1 scale
 * @param flux How much louder the spectrum got since the previous block. Peaks when a chord is
 * strummed.
 * @param flatness Spectral flatness, from near 0 for clear notes to about 0.5 or more for noise
 * (talking, rustling, fan noise)
 */
class ChromaFrame(val chroma: DoubleArray, val rms: Double, val flux: Double, val flatness: Double) {
    val isSilent: Boolean get() = chroma.all { it == 0.0 }
}

/**
 * Turns blocks of audio into chroma vectors (the strength of each of the 12 pitch classes), which
 * is what chord following compares against the chords in a tab. Finds the peaks in the spectrum,
 * places each at its interpolated frequency, and adds its log-compressed level to the nearest
 * pitch class.
 *
 * Pure Kotlin with no Android dependencies, so it can be unit tested. Not thread safe: buffers
 * are reused between calls.
 *
 * @param sampleRate Sample rate of the audio passed to [process]
 * @param windowSize Samples analyzed per call. Must be a power of two.
 * @param minHz Lowest frequency counted (below this, peaks are too close together to place)
 * @param maxHz Highest frequency counted
 * @param minRms Blocks quieter than this are treated as silence
 */
class ChromaExtractor(
    val sampleRate: Int,
    val windowSize: Int = DEFAULT_WINDOW_SIZE,
    minHz: Double = 75.0,
    maxHz: Double = 2200.0,
    private val minRms: Double = PitchDetector.DEFAULT_MIN_RMS,
) {
    private val fft = Fft(windowSize)
    private val re = DoubleArray(windowSize)
    private val im = DoubleArray(windowSize)
    private val hann = DoubleArray(windowSize) { 0.5 - 0.5 * cos(2 * PI * it / windowSize) }

    /** FFT magnitude of a full-scale sine with this window, so levels are on a 0..1 scale */
    private val fullScale = hann.sum() / 2
    private val minBin = maxOf(2, (minHz * windowSize / sampleRate).toInt())
    private val maxBin = minOf(windowSize / 2 - 2, (maxHz * windowSize / sampleRate).toInt() + 1)
    private val level = DoubleArray(maxBin + 2)
    private val previousLevel = DoubleArray(maxBin + 2)
    private val peakHz = DoubleArray(MAX_PEAKS)
    private val peakLevel = DoubleArray(MAX_PEAKS)
    private var peakCount = 0

    /**
     * Analyze the [windowSize] samples starting at [offset]
     */
    fun process(samples: FloatArray, offset: Int = 0): ChromaFrame {
        require(samples.size - offset >= windowSize) { "Need $windowSize samples, got ${samples.size - offset}" }

        var mean = 0.0
        for (i in 0 until windowSize) mean += samples[offset + i]
        mean /= windowSize
        var sumSquares = 0.0
        for (i in 0 until windowSize) {
            val v = samples[offset + i] - mean
            sumSquares += v * v
            re[i] = v * hann[i]
            im[i] = 0.0
        }
        val rms = sqrt(sumSquares / windowSize)
        if (rms < minRms) {
            previousLevel.fill(0.0)
            return ChromaFrame(DoubleArray(12), rms, 0.0, 1.0)
        }

        fft.transform(re, im)

        // log-compressed level of each bin, and the spectral flux since the last block
        var loudest = 0.0
        var flux = 0.0
        var sumMagnitude = 0.0
        var sumLogMagnitude = 0.0
        for (k in minBin - 1..maxBin + 1) {
            val magnitude = sqrt(re[k] * re[k] + im[k] * im[k]) / fullScale
            if (magnitude > loudest) loudest = magnitude
            level[k] = ln(1 + COMPRESSION * magnitude)
            sumMagnitude += magnitude
            sumLogMagnitude += ln(magnitude + 1e-12)
        }
        // geometric mean over arithmetic mean
        val binCount = maxBin - minBin + 3
        val flatness = if (sumMagnitude > 0) exp(sumLogMagnitude / binCount) / (sumMagnitude / binCount) else 1.0
        for (k in minBin..maxBin) {
            val rise = level[k] - previousLevel[k]
            if (rise > 0) flux += rise
            previousLevel[k] = level[k]
        }
        flux /= (maxBin - minBin + 1)

        // find the spectral peaks, lowest first
        val floor = ln(1 + COMPRESSION * loudest * PEAK_FLOOR)
        peakCount = 0
        for (k in minBin..maxBin) {
            val y = level[k]
            if (y <= floor || y <= level[k - 1] || y < level[k + 1]) continue
            // parabolic interpolation of the peak's true position between bins
            val a = level[k - 1]
            val c = level[k + 1]
            val denominator = a - 2 * y + c
            val shift = if (denominator != 0.0) (0.5 * (a - c) / denominator).coerceIn(-0.5, 0.5) else 0.0
            if (peakCount < MAX_PEAKS) {
                peakHz[peakCount] = (k + shift) * sampleRate / windowSize
                peakLevel[peakCount] = y - floor
                peakCount++
            }
        }

        // add each peak to its pitch class
        val chroma = DoubleArray(12)
        for (p in 0 until peakCount) {
            val hz = peakHz[p]
            val midi = 69 + 12 * log2(hz / 440.0)
            val nearest = midi.roundToInt()
            // peaks between two notes are less likely to be a played note
            val inTune = cos(PI * (midi - nearest))
            val pitchClass = ((nearest % 12) + 12) % 12
            val weight = if (isOvertone(p)) OVERTONE_WEIGHT else 1.0
            chroma[pitchClass] += peakLevel[p] * inTune * inTune * weight
        }

        val length = sqrt(chroma.sumOf { it * it })
        if (length > 0) for (i in 0 until 12) chroma[i] /= length
        return ChromaFrame(chroma, rms, flux, flatness)
    }

    /**
     * Whether peak [p] is probably the 3rd, 5th or 6th harmonic of a lower, louder peak. Those
     * harmonics land on a different pitch class (a fifth or a major third up), so counting them in
     * full makes an E minor chord look like E major. Octave harmonics land on the same pitch class,
     * so they're left alone.
     */
    private fun isOvertone(p: Int): Boolean {
        for (q in 0 until p) {
            if (peakLevel[q] < peakLevel[p] * 0.5) continue
            val ratio = peakHz[p] / peakHz[q]
            for (harmonic in OVERTONES) {
                if (abs(ratio - harmonic) < harmonic * OVERTONE_TOLERANCE) return true
            }
        }
        return false
    }

    companion object {
        private const val MAX_PEAKS = 256
        private val OVERTONES = doubleArrayOf(3.0, 5.0, 6.0)
        private const val OVERTONE_TOLERANCE = 0.025

        /** How much a peak that's probably an overtone counts towards its pitch class */
        private const val OVERTONE_WEIGHT = 0.25

        /** About 170 ms at 48 kHz: enough to separate notes a semitone apart from about 80 Hz up */
        const val DEFAULT_WINDOW_SIZE = 8192

        /** How much quiet peaks are boosted relative to loud ones */
        private const val COMPRESSION = 10.0

        /** Peaks quieter than this fraction of the loudest one are ignored as noise */
        private const val PEAK_FLOOR = 0.02
    }
}
