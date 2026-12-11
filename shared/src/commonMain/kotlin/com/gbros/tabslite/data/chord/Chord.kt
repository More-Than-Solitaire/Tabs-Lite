package com.gbros.tabslite.data.chord

import com.gbros.tabslite.utilities.AppLog
import com.gbros.tabslite.data.chord.Chord.useFlats
import com.gbros.tabslite.utilities.TAG
import kotlin.math.abs

object Chord {
    // region public methods

    /**
     * Transpose one chord a specified number of steps up or down. Also converts to the correct form
     * (flats vs sharps), reading a German H as B
     */
    fun transposeChord(chord: CharSequence, halfSteps: Int, useFlats: Boolean): String {
        val numSteps = abs(halfSteps)
        val up = halfSteps > 0

        val chordParts = chord.split('/').toTypedArray()  // handle chords with a base note like G/B
        for (i in chordParts.indices) {
            if (chordParts[i] != "") {
                // German notation writes B as H; read it as B so it transposes and finds chord shapes
                if (chordParts[i].startsWith('H')) chordParts[i] = "B" + chordParts[i].substring(1)
                if (up) {
                    // transpose up
                    for (j in 0 until numSteps) {
                        chordParts[i] = transposeUp(chordParts[i])
                    }
                } else {
                    // transpose down
                    for (j in 0 until numSteps) {
                        chordParts[i] = transposeDown(chordParts[i])
                    }
                }
                chordParts[i] = useFlats(chordParts[i], useFlats)
            }
        }

        return chordParts.joinToString("/")
    }

    // endregion

    // region private methods

    /**
     * Helper function to convert chords to the correct form (flats or sharps), depending on user
     * preference
     *
     * @param chordName: The chord name (e.g. A#m7 but not A#m7/G) to convert (e.g. Bbm7)
     * @param useFlats: Whether to convert sharps to flats (true) or flats to sharps (false)
     */
    fun useFlats(chordName: String, useFlats: Boolean): String {
        return when {
            useFlats && chordName.startsWith("A#", true) -> "Bb" + chordName.substring(2)
            !useFlats && chordName.startsWith("Bb", true) -> "A#" + chordName.substring(2)

            useFlats && chordName.startsWith("C#", true) -> "Db" + chordName.substring(2)
            !useFlats && chordName.startsWith("Db", true) -> "C#" + chordName.substring(2)

            useFlats && chordName.startsWith("D#", true) -> "Eb" + chordName.substring(2)
            !useFlats && chordName.startsWith("Eb", true) -> "D#" + chordName.substring(2)

            useFlats && chordName.startsWith("F#", true) -> "Gb" + chordName.substring(2)
            !useFlats && chordName.startsWith("Gb", true) -> "F#" + chordName.substring(2)

            useFlats && chordName.startsWith("G#", true) -> "Ab" + chordName.substring(2)
            !useFlats && chordName.startsWith("Ab", true) -> "G#" + chordName.substring(2)

            else -> chordName  // no change needed
        }
    }

    /**
     * Helper function to transpose a chord name up by one half step
     *
     * @param text: The chord name (e.g. A#m7) to transpose (e.g. Bm7)
     */
    private fun transposeUp(text: String): String {
        return when {
            // the enharmonic spellings of B, E, F and C
            text.startsWith("Cb", true) -> "C" + text.substring(2)
            text.startsWith("Fb", true) -> "F" + text.substring(2)
            text.startsWith("E#", true) -> "F#" + text.substring(2)
            text.startsWith("B#", true) -> "C#" + text.substring(2)
            text.startsWith("A#", true) -> "B" + text.substring(2)
            text.startsWith("Ab", true) -> "A" + text.substring(2)
            text.startsWith("A", true) -> "A#" + text.substring(1)
            text.startsWith("Bb", true) -> "B" + text.substring(2)
            text.startsWith("B", true) -> "C" + text.substring(1)
            text.startsWith("C#", true) -> "D" + text.substring(2)
            text.startsWith("C", true) -> "C#" + text.substring(1)
            text.startsWith("D#", true) -> "E" + text.substring(2)
            text.startsWith("Db", true) -> "D" + text.substring(2)
            text.startsWith("D", true) -> "D#" + text.substring(1)
            text.startsWith("Eb", true) -> "E" + text.substring(2)
            text.startsWith("E", true) -> "F" + text.substring(1)
            text.startsWith("F#", true) -> "G" + text.substring(2)
            text.startsWith("F", true) -> "F#" + text.substring(1)
            text.startsWith("G#", true) -> "A" + text.substring(2)
            text.startsWith("Gb", true) -> "G" + text.substring(2)
            text.startsWith("G", true) -> "G#" + text.substring(1)
            else -> {
                AppLog.e(TAG, "Weird Chord not transposed: $text")
                text
            }
        }
    }

    /**
     * Helper function to transpose a chord name down by one half step
     *
     * @param text: The chord name (e.g. A#m7) to transpose (e.g. Am7)
     */
    private fun transposeDown(text: String): String {
        return when {
            // the enharmonic spellings of B, E, F and C
            text.startsWith("Cb", true) -> "A#" + text.substring(2)
            text.startsWith("Fb", true) -> "D#" + text.substring(2)
            text.startsWith("E#", true) -> "E" + text.substring(2)
            text.startsWith("B#", true) -> "B" + text.substring(2)
            text.startsWith("A#", true) -> "A" + text.substring(2)
            text.startsWith("Ab", true) -> "G" + text.substring(2)
            text.startsWith("A", true) -> "G#" + text.substring(1)
            text.startsWith("Bb", true) -> "A" + text.substring(2)
            text.startsWith("B", true) -> "A#" + text.substring(1)
            text.startsWith("C#", true) -> "C" + text.substring(2)
            text.startsWith("C", true) -> "B" + text.substring(1)
            text.startsWith("D#", true) -> "D" + text.substring(2)
            text.startsWith("Db", true) -> "C" + text.substring(2)
            text.startsWith("D", true) -> "C#" + text.substring(1)
            text.startsWith("Eb", true) -> "D" + text.substring(2)
            text.startsWith("E", true) -> "D#" + text.substring(1)
            text.startsWith("F#", true) -> "F" + text.substring(2)
            text.startsWith("F", true) -> "E" + text.substring(1)
            text.startsWith("G#", true) -> "G" + text.substring(2)
            text.startsWith("Gb", true) -> "F" + text.substring(2)
            text.startsWith("G", true) -> "F#" + text.substring(1)
            else -> {
                AppLog.e(TAG, "Weird Chord not transposed: $text")
                text
            }
        }
    }

    // endregion
}