package com.gbros.tabslite.data.chord

/**
 * How chord and note names are shown. Only changes what's drawn: tabs, transposing, and chord
 * lookups always use English names.
 */
enum class ChordNotation {
    /**
     * C D E F G A B
     */
    English,

    /**
     * As in German-speaking and much of Central and Northern Europe: B is written H, and the note
     * between A and H (Bb or A#) is written B
     */
    German,

    /**
     * Do Re Mi Fa Sol La Si, keeping the accidental and the rest of the chord (Fa#m7, Sib/Re)
     */
    Solfege;

    /**
     * [chord] (an English chord like Bbm7/D, or a note like F#) written in this notation. Anything
     * that isn't a chord, like N.C., is left as it is.
     */
    fun display(chord: String): String {
        if (this == English) return chord
        return chord.split('/').joinToString("/") { displayPart(it) }
    }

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
        val NATURALS = mapOf('C' to 0, 'D' to 2, 'E' to 4, 'F' to 5, 'G' to 7, 'A' to 9, 'B' to 11)
        val SOLFEGE = mapOf('C' to "Do", 'D' to "Re", 'E' to "Mi", 'F' to "Fa", 'G' to "Sol", 'A' to "La", 'B' to "Si")
    }
}
