package com.gbros.tabslite.data.chord

/**
 * How chord names spell each quality, shared by [PianoChord] and [ChordSimplifier] so both read the same names. Longer
 * spellings come before those they start with. Ported to the web as `chordSpellings.ts`.
 */
internal object ChordSpellings {
    /** Major, or a major seventh; [majorLength] also knows `ma` */
    private val MAJOR = listOf("major", "Major", "maj", "Maj", "MAJ", "Ma", "M", "Δ", "^")
    /** Minor */
    val MINOR = listOf("minor", "min", "mi", "m", "-")
    /** Diminished */
    val DIMINISHED = listOf("dim", "°", "º", "o")
    /** Half-diminished (m7b5) */
    val HALF_DIMINISHED = listOf("ø")
    /** Augmented, besides a `+`, which can also raise the number after it */
    val AUGMENTED = listOf("aug", "Aug")
    /** An added note, before its number */
    val ADDED = listOf("add", "Add")

    /** How many characters of [suffix] say "major" at [start], or 0 if it doesn't say so there */
    fun majorLength(suffix: String, start: Int): Int {
        // "ma" only counts before a number (Cma7), or Cmadd9 would be read as major
        val ma = suffix.startsWith("ma", start) || suffix.startsWith("MA", start)
        if (ma && suffix.getOrNull(start + 2) in '0'..'9') return 2
        // the "a" of CMadd9 and CMaug isn't part of "Ma"
        if (suffix.startsWith("Madd", start) || suffix.startsWith("Maug", start)) return 1
        return lengthAt(MAJOR, suffix, start)
    }

    /** The length of the first of [spellings] that [suffix] has at [start], or 0 if it has none of them there */
    fun lengthAt(spellings: List<String>, suffix: String, start: Int): Int =
        spellings.firstOrNull { suffix.startsWith(it, start) }?.length ?: 0
}
