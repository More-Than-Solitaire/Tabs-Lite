package com.gbros.tabslite.audio

import kotlin.math.sqrt

/** The chroma a chord is expected to produce, for comparing with what [ChromaExtractor] hears */
object ChordTemplate {
    /**
     * Pitch classes have C = 0; [offset] is semitones to shift the chord by (for a capo or a
     * different tuning). Real strings also sound each note's 3rd and 5th harmonics, which [calibration] weighs.
     */
    fun of(
        pitchClasses: Set<Int>,
        root: Int,
        bass: Int?,
        offset: Int = 0,
        calibration: ChordFollowCalibration = ChordFollowCalibration.DEFAULT,
    ): DoubleArray {
        val notes = DoubleArray(12)
        for (pitchClass in pitchClasses) {
            notes[pitchClass] = when {
                pitchClass == root || pitchClass == bass -> calibration.rootWeight
                isExtension(pitchClass, pitchClasses, root) -> calibration.extensionWeight
                else -> calibration.toneWeight
            }
        }
        val template = notes.copyOf()
        for (pitchClass in 0 until 12) {
            template[(pitchClass + 7) % 12] += notes[pitchClass] * calibration.fifthAboveWeight
            template[(pitchClass + 4) % 12] += notes[pitchClass] * calibration.majorThirdAboveWeight
        }
        return DoubleArray(12) { template[((it - offset) % 12 + 12) % 12] }
    }

    /**
     * Whether [pitchClass] is added to the chord's triad (a 6th, 7th, 9th, 11th or 13th), which players often leave out (G for G9).
     * A 2nd or 4th without a third, and a b5 or #5 without a 7th, are part of a triad instead.
     */
    fun isExtension(pitchClass: Int, pitchClasses: Set<Int>, root: Int): Boolean {
        val intervals = pitchClasses.map { ((it - root) % 12 + 12) % 12 }.toSet()
        val hasThird = 3 in intervals || 4 in intervals
        val hasSeventh = 10 in intervals || 11 in intervals
        return when (((pitchClass - root) % 12 + 12) % 12) {
            0, 3, 4, 7 -> false
            2, 5 -> hasThird
            6, 8 -> hasSeventh && 7 in intervals
            else -> true
        }
    }

    /** [pitchClasses] without the notes [isExtension] says are added to the triad (A for A6); the same set if there are none */
    fun simplified(pitchClasses: Set<Int>, root: Int): Set<Int> =
        pitchClasses.filterNot { it != root && isExtension(it, pitchClasses, root) }.toSet()

    /** From -1 to 1 (Pearson correlation, so a flat chroma from noise doesn't match anything) */
    fun match(chroma: DoubleArray, template: DoubleArray): Double {
        val meanA = chroma.average()
        val meanB = template.average()
        var dot = 0.0
        var lengthA = 0.0
        var lengthB = 0.0
        for (i in 0 until 12) {
            val a = chroma[i] - meanA
            val b = template[i] - meanB
            dot += a * b
            lengthA += a * a
            lengthB += b * b
        }
        if (lengthA == 0.0 || lengthB == 0.0) return 0.0
        return dot / sqrt(lengthA * lengthB)
    }
}
