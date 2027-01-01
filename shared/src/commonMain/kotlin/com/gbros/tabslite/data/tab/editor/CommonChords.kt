package com.gbros.tabslite.data.tab.editor

/** The chords the chord picker suggests when the tab doesn't use them yet */
object CommonChords {
    /** The roots the chord picker suggests */
    val ROOTS: List<String> = listOf("C", "D", "E", "F", "G", "A", "B", "Bb", "Eb", "F#", "C#", "Ab")
    /** The kinds of chord the chord picker suggests, each written after a root */
    val KINDS: List<String> = listOf("", "m", "7", "m7", "maj7", "sus2", "sus4", "add9", "dim", "aug")

    /** Every root in each kind, the kinds in order */
    val ALL: List<String> = KINDS.flatMap { kind -> ROOTS.map { root -> root + kind } }

    /** The most chords suggested at once */
    private const val MAX_SUGGESTIONS = 18

    /** The chords to suggest once [typed] is in the chord picker, the tab's [usedChords] first; those that start with it, ignoring case */
    fun suggestions(typed: String, usedChords: List<String>): List<String> =
        (usedChords + ALL).distinct().filter { it.startsWith(typed.trim(), ignoreCase = true) }.take(MAX_SUGGESTIONS)
}
