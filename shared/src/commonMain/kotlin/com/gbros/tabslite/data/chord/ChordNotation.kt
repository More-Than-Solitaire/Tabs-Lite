package com.gbros.tabslite.data.chord

/**
 * How chord and note names are shown. Only changes what's drawn: tabs, transposing, and chord
 * lookups always use English names.
 */
enum class ChordNotation {
    English,
    German,
    Solfege;

    /** [chord] is in English names; anything that isn't a chord, like N.C., is left as it is. */
    fun display(chord: String): String {
        if (this == English) return chord
        return chord.split('/').joinToString("/") { displayPart(it) }
    }

    /** One slash-separated part of a chord, with the note it starts with written in this notation */
    private fun displayPart(part: String): String {
        val letter = part.firstOrNull() ?: return part
        if (letter !in NATURALS) return part
        val accidental = part.getOrNull(1)?.takeIf { it == '#' || it == 'b' }
        val rootLength = if (accidental == null) 1 else 2
        val rest = part.substring(rootLength)

        return when (this) {
            English -> part
            German -> {
                val pitchClass = (NATURALS.getValue(letter) + when (accidental) { '#' -> 1; 'b' -> -1; else -> 0 } + 12) % 12
                when {
                    pitchClass == 10 -> "B$rest"  // Bb and A# are both B
                    letter == 'B' && accidental == null -> "H$rest"
                    else -> part
                }
            }
            Solfege -> SOLFEGE.getValue(letter) + (accidental?.toString() ?: "") + rest
        }
    }

    private companion object {
        /** The pitch class of each natural note letter (C = 0) */
        val NATURALS = NoteNames.NATURAL_PITCH_CLASSES
        /** The solfège name of each natural note letter */
        val SOLFEGE = mapOf('C' to "Do", 'D' to "Re", 'E' to "Mi", 'F' to "Fa", 'G' to "Sol", 'A' to "La", 'B' to "Si")
    }
}
