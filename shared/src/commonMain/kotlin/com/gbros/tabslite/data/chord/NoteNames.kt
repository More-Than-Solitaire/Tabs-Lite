package com.gbros.tabslite.data.chord

/** Pitch classes are semitones above C. */
internal object NoteNames {
    /** The pitch class of each natural note letter, uppercase only */
    val NATURAL_PITCH_CLASSES = mapOf('C' to 0, 'D' to 2, 'E' to 4, 'F' to 5, 'G' to 7, 'A' to 9, 'B' to 11)
    /** Each pitch class's name, with sharps for the black keys */
    private val SHARP_NAMES = listOf("C", "C#", "D", "D#", "E", "F", "F#", "G", "G#", "A", "A#", "B")
    /** Each pitch class's name, with flats for the black keys */
    private val FLAT_NAMES = listOf("C", "Db", "D", "Eb", "E", "F", "Gb", "G", "Ab", "A", "Bb", "B")

    /** Whether [pitchClass] is a black key, which has a sharp name and a flat one */
    fun isBlackKey(pitchClass: Int): Boolean = SHARP_NAMES[pitchClass].length > 1

    /** [pitchClass] is 0 to 11 */
    fun name(pitchClass: Int, useFlats: Boolean): String = if (useFlats) FLAT_NAMES[pitchClass] else SHARP_NAMES[pitchClass]

    /** A solfège note in capitals, starting a chord name or its bass; `FAug` and `FAdd9` are F chords */
    private val SOLFEGE = Regex("(^|/)(DO|RE|MI|FA(?!ug|dd)|SOL|LA|SI)")
    /** The letter of each solfège note */
    private val SOLFEGE_LETTERS = mapOf("DO" to "C", "RE" to "D", "MI" to "E", "FA" to "F", "SOL" to "G", "LA" to "A", "SI" to "B")

    /** [chord] with solfège notes in capitals as letters (SOLm/RE is Gm/D). Only capitals, since Do is a D diminished. */
    fun withLetters(chord: String): String = SOLFEGE.replace(chord) { it.groupValues[1] + SOLFEGE_LETTERS.getValue(it.groupValues[2]) }

    /** The note's pitch class and how many characters its name takes, or null if there's no note name there */
    fun noteAt(text: String, start: Int = 0): Pair<Int, Int>? {
        val natural = text.getOrNull(start)?.let { NATURAL_PITCH_CLASSES[it] } ?: return null
        return when (text.getOrNull(start + 1)) {
            '#', '♯' -> Pair((natural + 1) % 12, 2)
            'b', '♭' -> Pair((natural + 11) % 12, 2)
            else -> Pair(natural, 1)
        }
    }
}
