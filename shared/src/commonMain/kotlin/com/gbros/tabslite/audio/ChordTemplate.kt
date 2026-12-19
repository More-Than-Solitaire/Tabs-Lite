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
            notes[pitchClass] = if (pitchClass == root || pitchClass == bass) calibration.rootWeight else calibration.toneWeight
        }
        val template = notes.copyOf()
        for (pitchClass in 0 until 12) {
            template[(pitchClass + 7) % 12] += notes[pitchClass] * calibration.fifthAboveWeight
            template[(pitchClass + 4) % 12] += notes[pitchClass] * calibration.majorThirdAboveWeight
        }
        return DoubleArray(12) { template[((it - offset) % 12 + 12) % 12] }
    }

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
