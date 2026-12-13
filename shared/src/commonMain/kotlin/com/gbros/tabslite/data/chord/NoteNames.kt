package com.gbros.tabslite.data.chord

/**
 * Note names and their pitch classes (semitones above C), for the code that reads chord names
 */
internal object NoteNames {
    val NATURAL_PITCH_CLASSES = mapOf('C' to 0, 'D' to 2, 'E' to 4, 'F' to 5, 'G' to 7, 'A' to 9, 'B' to 11)
    private val SHARP_NAMES = listOf("C", "C#", "D", "D#", "E", "F", "F#", "G", "G#", "A", "A#", "B")
    private val FLAT_NAMES = listOf("C", "Db", "D", "Eb", "E", "F", "Gb", "G", "Ab", "A", "Bb", "B")

    /** Whether [pitchClass] is a black key, which has a sharp name and a flat one */
    fun isBlackKey(pitchClass: Int): Boolean = SHARP_NAMES[pitchClass].length > 1

    /**
     * The name of [pitchClass] (0 to 11), a black key with a flat (Bb) if [useFlats], otherwise a sharp (A#)
     */
    fun name(pitchClass: Int, useFlats: Boolean): String = if (useFlats) FLAT_NAMES[pitchClass] else SHARP_NAMES[pitchClass]

    /**
     * The note name (C, F#, Bb) at [start] in [text]
     *
     * @return The note's pitch class and how many characters its name takes, or null if there's no
     * note name there
     */
    fun noteAt(text: String, start: Int = 0): Pair<Int, Int>? {
        val natural = text.getOrNull(start)?.let { NATURAL_PITCH_CLASSES[it] } ?: return null
        return when (text.getOrNull(start + 1)) {
            '#', '♯' -> Pair((natural + 1) % 12, 2)
            'b', '♭' -> Pair((natural + 11) % 12, 2)
            else -> Pair(natural, 1)
        }
    }
}
