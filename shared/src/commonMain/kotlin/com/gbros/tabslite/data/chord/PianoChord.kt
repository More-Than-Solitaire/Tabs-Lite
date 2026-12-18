package com.gbros.tabslite.data.chord

/**
 * One way to play a chord on the piano.
 *
 * @param chordId The chord name this voicing was generated for (e.g. G/B)
 * @param keys The keys to press, as semitone indexes from the C at the left edge of the keyboard,
 * in ascending order
 * @param bassKey The bass note for slash chords (e.g. the B in G/B), as a semitone index from the
 * same C. Always lower than every key in [keys]. Null when the chord has no separate bass note.
 * @param inversion 0 for root position, 1 for first inversion, etc.
 */
data class PianoChordVoicing(
    val chordId: String,
    val keys: List<Int>,
    val bassKey: Int?,
    val inversion: Int,
) {
    /**
     * Every key pressed in this voicing, including the bass note
     */
    val allKeys: List<Int>
        get() = listOfNotNull(bassKey) + keys
}

/**
 * Works out piano voicings from chord names, so piano chords don't need any data from the backend.
 */
object PianoChord {

    /**
     * Chords with more notes than this only get a root position voicing, since inversions of big
     * extended chords get too wide to be useful
     */
    private const val MAX_NOTES_FOR_INVERSIONS = 4

    /**
     * Generate the voicings (root position first, then inversions) for a chord name like Am7, G/B or
     * F#m7b5.
     *
     * @return The voicings for this chord, or null if the chord name couldn't be understood
     */
    fun voicings(chordName: String): List<PianoChordVoicing>? {
        val notes = notes(chordName) ?: return null
        val bassPitchClass = notes.bass

        // with a separate bass note, play the chord in the octave above it
        val chordOffset = if (bassPitchClass != null) 12 else 0
        val rootPosition = notes.intervals.map { it + notes.root + chordOffset }.sorted()

        val inversionCount = if (rootPosition.size <= MAX_NOTES_FOR_INVERSIONS) rootPosition.size else 1
        val voicings = (0 until inversionCount).map { inversion ->
            var keys = (rootPosition.drop(inversion) + rootPosition.take(inversion).map { it + 12 }).sorted()
            if (bassPitchClass == null) {
                // move the voicing down so it starts in the first octave of the keyboard
                val shift = (keys.first() / 12) * 12
                keys = keys.map { it - shift }
            }
            PianoChordVoicing(chordName, keys, bassPitchClass, inversion)
        }

        // for slash chords where the bass is also in the chord (e.g. C/E), show the inversion that
        // starts on the bass note first
        if (bassPitchClass != null) {
            val matchingInversion = voicings.indexOfFirst { it.keys.first() % 12 == bassPitchClass }
            if (matchingInversion > 0) {
                return listOf(voicings[matchingInversion]) + voicings.filterIndexed { i, _ -> i != matchingInversion }
            }
        }

        return voicings
    }

    /**
     * The notes of a chord, as pitch classes (C = 0)
     *
     * @param bass The bass note of a slash chord (the B in G/B), or null
     * @param intervals The chord's notes in semitones above its [root], starting with 0 for the root
     */
    internal class Notes(val root: Int, val bass: Int?, val intervals: List<Int>) {
        /** Every pitch class in the chord, including the bass note */
        val pitchClasses: Set<Int> get() = (intervals.map { (root + it) % 12 } + listOfNotNull(bass)).toSet()
    }

    /**
     * The notes of a chord name like Am7, G/B or F#m7b5, or null if the name couldn't be understood
     */
    internal fun notes(chordName: String): Notes? {
        val name = chordName.trim().replace("6/9", "69")
        val slashIndex = name.indexOf('/')
        val chordPart = if (slashIndex >= 0) name.substring(0, slashIndex) else name

        val bassPitchClass = if (slashIndex >= 0) {
            val (pitchClass, length) = NoteNames.noteAt(name, slashIndex + 1) ?: return null
            if (slashIndex + 1 + length != name.length) return null  // something other than a note after the slash
            pitchClass
        } else {
            null
        }

        val (rootPitchClass, rootLength) = NoteNames.noteAt(chordPart) ?: return null
        val intervals = parseIntervals(chordPart.substring(rootLength)) ?: return null
        return Notes(rootPitchClass, bassPitchClass, intervals)
    }

    /**
     * Get the name of the note for a key on the keyboard
     *
     * @param key The semitone index from the C at the left edge of the keyboard
     * @param useFlats Whether to name black keys with flats (Bb) or sharps (A#)
     */
    fun noteName(key: Int, useFlats: Boolean): String = NoteNames.name(key.mod(12), useFlats)

    /**
     * Turn a chord suffix (everything after the root note, e.g. m7b5, maj9, 7sus4, add9) into the
     * chord's intervals in semitones above the root.
     *
     * @return The intervals, starting with 0 for the root, or null if the suffix couldn't be understood
     */
    private fun parseIntervals(rawSuffix: String): List<Int>? {
        val suffix = rawSuffix.filterNot { it == '(' || it == ')' || it == ' ' || it == ',' }

        var third: Int? = 4
        var fifth: Int? = 7
        var seventh: Int? = null
        var diminished = false
        var hasExtension = false
        val extras = mutableListOf<Int>()

        var i = 0
        fun at(token: String) = suffix.startsWith(token, i)

        // seventh interval for the current chord quality
        fun seventhInterval(major: Boolean) = when {
            major -> 11
            diminished -> 9
            else -> 10
        }

        // apply an extension number like 7, maj9 or 13
        fun applyExtension(number: Int, major: Boolean): Boolean {
            when (number) {
                2 -> extras.add(2)
                4 -> third = 5
                5 -> third = null
                6 -> extras.add(9)
                69 -> extras.addAll(listOf(9, 14))
                7 -> seventh = seventhInterval(major)
                9 -> { seventh = seventhInterval(major); extras.add(14) }
                11 -> { seventh = seventhInterval(major); extras.addAll(listOf(14, 17)) }
                13 -> { seventh = seventhInterval(major); extras.addAll(listOf(14, 21)) }
                else -> return false
            }
            hasExtension = true
            return true
        }

        // read a number at the current position, or null if there's none. A number too long for an
        // Int is returned as -1, which no chord uses, so it's rejected like any other unknown number
        // (as the web's port does) instead of looking like no number at all
        fun readNumber(): Int? {
            val digits = suffix.drop(i).takeWhile { it.isAsciiDigit() }
            if (digits.isEmpty()) return null
            i += digits.length
            return digits.toIntOrNull() ?: -1
        }

        // chord quality, only at the start of the suffix
        val majorPrefixes = listOf("maj", "Maj", "MAJ", "M", "Δ", "^")
        when {
            majorPrefixes.any { at(it) } -> { /* major extension, handled in the loop */ }
            at("min") -> { third = 3; i += 3 }
            at("mi") -> { third = 3; i += 2 }
            at("m") || at("-") -> { third = 3; i += 1 }
            at("dim") -> { third = 3; fifth = 6; diminished = true; i += 3 }
            at("°") || at("o") -> { third = 3; fifth = 6; diminished = true; i += 1 }
            at("ø") -> { third = 3; fifth = 6; seventh = 10; i += 1 }
            at("aug") -> { fifth = 8; i += 3 }
            // augmented, or an augmented seventh, ninth, ... (C+7 is Caug7). C+5 is read in the loop.
            at("+") && suffix.drop(i + 1).takeWhile { it.isAsciiDigit() }.let { it.isEmpty() || it in AUGMENTED_EXTENSIONS } -> { fifth = 8; i += 1 }
        }

        while (i < suffix.length) {
            when {
                at("add") -> {
                    i += 3
                    val added = when (readNumber()) {
                        2 -> 2
                        4 -> 5
                        6, 13 -> 9
                        9 -> 14
                        11 -> 17
                        else -> return null
                    }
                    extras.add(added)
                }
                at("sus") -> {
                    i += 3
                    third = when (suffix.getOrNull(i)) {
                        '2' -> { i += 1; 2 }
                        '4' -> { i += 1; 5 }
                        else -> 5
                    }
                }
                at("no3") -> { third = null; i += 3 }
                at("no5") -> { fifth = null; i += 3 }
                !hasExtension && majorPrefixes.any { at(it) } -> {
                    val isDelta = at("Δ") || at("^")
                    i += majorPrefixes.first { at(it) }.length
                    val number = readNumber()
                    if (number != null) {
                        if (!applyExtension(number, major = true)) return null
                    } else if (isDelta) {
                        applyExtension(7, major = true)  // a bare triangle means maj7
                    }
                    // otherwise "Cmaj" is just a major triad
                }
                !hasExtension && suffix[i].isAsciiDigit() -> {
                    val number = readNumber() ?: return null
                    if (!applyExtension(number, major = false)) return null
                }
                at("b") || at("-") || at("#") || at("+") -> {
                    val flat = at("b") || at("-")
                    i += 1
                    when (readNumber()) {
                        5 -> fifth = if (flat) 6 else 8
                        9 -> extras.add(if (flat) 13 else 15)
                        11 -> extras.add(if (flat) 16 else 18)
                        13 -> extras.add(if (flat) 20 else 22)
                        null -> if (!flat) fifth = 8 else return null  // a trailing + means augmented
                        else -> return null
                    }
                }
                at("aug") -> { fifth = 8; i += 3 }
                else -> return null  // something we don't understand
            }
        }

        val intervals = listOfNotNull(0, third, fifth, seventh) + extras
        // drop doubled notes (e.g. add2 alongside a 9th), keeping the lowest
        return intervals.distinctBy { it % 12 }
    }

    /**
     * Only 0-9 are digits in chord names, as in the web's port, so other scripts' digits aren't read
     * as numbers
     */
    private fun Char.isAsciiDigit() = this in '0'..'9'

    /** The extensions an augmented chord's + can come right before, as in C+7 */
    private val AUGMENTED_EXTENSIONS = setOf("7", "9", "11", "13")
}
