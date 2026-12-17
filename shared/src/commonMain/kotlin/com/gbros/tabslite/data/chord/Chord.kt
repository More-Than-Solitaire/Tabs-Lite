package com.gbros.tabslite.data.chord

object Chord {
    /**
     * [chord] moved by [halfSteps], with its root and bass note (the B of G/B) written with flats
     * if [useFlats], otherwise with sharps. A German H is read as B. Anything that doesn't start
     * with a note (N.C., the 9 of C6/9) is left as it is.
     */
    fun transposeChord(chord: CharSequence, halfSteps: Int, useFlats: Boolean): String =
        chord.split('/').joinToString("/") { transposeNote(it, halfSteps, useFlats) }

    /**
     * [text] with the note it starts with moved by [halfSteps]
     */
    private fun transposeNote(text: String, halfSteps: Int, useFlats: Boolean): String {
        // German notation writes B as H; read it as B so it transposes and finds chord shapes
        val name = if (text.startsWith('H')) "B" + text.substring(1) else text
        val natural = name.firstOrNull()?.let { NoteNames.NATURAL_PITCH_CLASSES[it.uppercaseChar()] } ?: return name
        val accidental = when (name.getOrNull(1)) {
            '#', '♯' -> 1
            'b', 'B', '♭' -> -1
            else -> 0
        }
        val pitchClass = (natural + accidental + halfSteps).mod(12)

        // a note that isn't moved keeps its spelling (Cb, E#, a lowercase a), unless it's a black
        // key written the other way
        val writtenWithFlat = accidental < 0
        if (halfSteps == 0 && (accidental == 0 || !NoteNames.isBlackKey(pitchClass) || writtenWithFlat == useFlats)) return name

        return NoteNames.name(pitchClass, useFlats) + name.substring(if (accidental == 0) 1 else 2)
    }
}
