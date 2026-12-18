package com.gbros.tabslite.audio

import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

/**
 * Twiddle factors and the bit-reversal table are computed once, so one instance can be reused for
 * every audio frame.
 */
class Fft(
    /** How many points each transform has: a power of two, at least 2 */
    val size: Int,
) {
    /** cos(2πk / [size]) for each k below [size] / 2 */
    private val cosTable: DoubleArray
    /** sin(2πk / [size]) for each k below [size] / 2 */
    private val sinTable: DoubleArray
    /** Each index with its bits reversed, for reordering the input */
    private val bitReversed: IntArray

    init {
        require(size >= 2 && (size and (size - 1)) == 0) { "FFT size must be a power of two" }
        cosTable = DoubleArray(size / 2) { cos(2.0 * PI * it / size) }
        sinTable = DoubleArray(size / 2) { sin(2.0 * PI * it / size) }
        val bits = size.countTrailingZeroBits()
        bitReversed = IntArray(size) { reverseBits(it, bits) }
    }

    /**
     * With [inverse] the result is scaled by 1/size, so a forward and inverse transform round-trips
     * the input.
     */
    fun transform(re: DoubleArray, im: DoubleArray, inverse: Boolean = false) {
        for (i in 0 until size) {
            val j = bitReversed[i]
            if (j > i) {
                var t = re[i]; re[i] = re[j]; re[j] = t
                t = im[i]; im[i] = im[j]; im[j] = t
            }
        }

        val sign = if (inverse) 1.0 else -1.0
        var half = 1
        while (half < size) {
            val step = size / (half * 2)
            var start = 0
            while (start < size) {
                var k = 0
                for (offset in 0 until half) {
                    val wr = cosTable[k]
                    val wi = sign * sinTable[k]
                    val a = start + offset
                    val b = a + half
                    val tr = re[b] * wr - im[b] * wi
                    val ti = re[b] * wi + im[b] * wr
                    re[b] = re[a] - tr
                    im[b] = im[a] - ti
                    re[a] += tr
                    im[a] += ti
                    k += step
                }
                start += half * 2
            }
            half *= 2
        }

        if (inverse) {
            val scale = 1.0 / size
            for (i in 0 until size) {
                re[i] *= scale
                im[i] *= scale
            }
        }
    }

    /** [value]'s lowest [bits] bits in reverse order */
    private fun reverseBits(value: Int, bits: Int): Int {
        var remaining = value
        var reversed = 0
        repeat(bits) {
            reversed = (reversed shl 1) or (remaining and 1)
            remaining = remaining ushr 1
        }
        return reversed
    }
}
