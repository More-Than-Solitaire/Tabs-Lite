package com.gbros.tabslite.audio

import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.ln
import kotlin.math.log2
import kotlin.math.roundToInt
import kotlin.math.sqrt

/** [chroma] is indexed by pitch class (C = 0 … B = 11), scaled to unit length; all zeros for silence. */
class ChromaFrame(
    /** How strongly each pitch class sounds */
    val chroma: DoubleArray,
    /** The block's RMS level, with samples on a -1..1 scale */
    val rms: Double,
    /** How much louder the spectrum got since the previous block, averaged over the bins */
    val flux: Double,
    /** Spectral flatness, low for clear notes and high for noise; 1 for silence */
    val flatness: Double,
) {
    /** Whether [chroma] is all zeros, as it is for silence */
    val isSilent: Boolean get() = chroma.all { it == 0.0 }
}

/** Not thread safe: buffers are reused between calls. [windowSize] must be a power of two. */
class ChromaExtractor(
    /** The sample rate of the audio passed to [process], in Hz */
    val sampleRate: Int,
    /** How many samples each call to [process] analyzes */
    val windowSize: Int = DEFAULT_WINDOW_SIZE,
    minHz: Double = 75.0,
    maxHz: Double = 2200.0,
    /** Blocks with a lower RMS level than this are treated as silence */
    private val minRms: Double = PitchDetector.DEFAULT_MIN_RMS,
) {
    /** Transforms the windowed block */
    private val fft = Fft(windowSize)
    /** The real parts the FFT works on */
    private val re = DoubleArray(windowSize)
    /** The imaginary parts the FFT works on */
    private val im = DoubleArray(windowSize)
    /** The Hann window applied to each block before the FFT */
    private val hann = DoubleArray(windowSize) { 0.5 - 0.5 * cos(2 * PI * it / windowSize) }

    /** FFT magnitude of a full-scale sine with this window, so levels are on a 0..1 scale */
    private val fullScale = hann.sum() / 2
    /** The lowest FFT bin counted */
    private val minBin = maxOf(2, (minHz * windowSize / sampleRate).toInt())
    /** The highest FFT bin counted */
    private val maxBin = minOf(windowSize / 2 - 2, (maxHz * windowSize / sampleRate).toInt() + 1)
    /** Each bin's log-compressed magnitude in this block */
    private val level = DoubleArray(maxBin + 2)
    /** [level] in the previous block, for the flux; zeros after silence */
    private val previousLevel = DoubleArray(maxBin + 2)
    /** The frequencies of this block's spectral peaks, interpolated between bins, in Hz */
    private val peakHz = DoubleArray(MAX_PEAKS)
    /** How far each of this block's peaks rises above the noise floor */
    private val peakLevel = DoubleArray(MAX_PEAKS)
    /** How many of [peakHz] and [peakLevel] this block filled */
    private var peakCount = 0

    /** Analyzes the [windowSize] samples of [samples] starting at [offset] */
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
        val binCount = maxBin - minBin + 3
        val flatness = if (sumMagnitude > 0) exp(sumLogMagnitude / binCount) / (sumMagnitude / binCount) else 1.0
        for (k in minBin..maxBin) {
            val rise = level[k] - previousLevel[k]
            if (rise > 0) flux += rise
            previousLevel[k] = level[k]
        }
        flux /= (maxBin - minBin + 1)

        val floor = ln(1 + COMPRESSION * loudest * PEAK_FLOOR)
        peakCount = 0
        for (k in minBin..maxBin) {
            val y = level[k]
            if (y <= floor || y <= level[k - 1] || y < level[k + 1]) continue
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
     * The 3rd, 5th and 6th harmonics land on a different pitch class (a fifth or a major third up),
     * so counting them in full makes an E minor chord look like E major.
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
        /** At most this many spectral peaks are counted per block */
        private const val MAX_PEAKS = 256
        /** The harmonics checked for, each landing on a different pitch class from its fundamental */
        private val OVERTONES = doubleArrayOf(3.0, 5.0, 6.0)
        /** How far a frequency ratio may be from a harmonic, as a fraction of it, and still count as that harmonic */
        private const val OVERTONE_TOLERANCE = 0.025

        /** How much a peak that's probably an overtone counts towards its pitch class */
        private const val OVERTONE_WEIGHT = 0.25

        /** About 170 ms at 48 kHz */
        const val DEFAULT_WINDOW_SIZE = 8192

        /** Each level is ln(1 + COMPRESSION × magnitude): higher boosts quiet peaks more relative to loud ones */
        private const val COMPRESSION = 10.0

        /** Peaks quieter than this fraction of the loudest one are ignored as noise */
        private const val PEAK_FLOOR = 0.02
    }
}
