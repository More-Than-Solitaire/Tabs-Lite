package com.gbros.tabslite.data.chord

/**
 * Keys are semitone indexes from the C at the left edge of the keyboard, [keys] in ascending order and
 * [bassKey] (a slash chord's bass) lower than all of them. [inversion] is 0 for root position.
 */
data class PianoChordVoicing(
    /** The chord name this voicing was generated for (e.g. G/B) */
    val chordId: String,
    /** The keys to press besides [bassKey] */
    val keys: List<Int>,
    /** The key of a slash chord's bass note, or null if the name has no slash bass note */
    val bassKey: Int?,
    /** 0 for root position, 1 for the first inversion, and so on */
    val inversion: Int,
) {
    /** Every key pressed in this voicing, the bass note first */
    val allKeys: List<Int>
        get() = listOfNotNull(bassKey) + keys
}

/** Works out piano voicings from chord names, so piano chords don't need any data from the backend. */
object PianoChord {

    /**
     * Bigger chords only get a root position voicing, since inversions of big extended chords get
     * too wide to be useful
     */
    private const val MAX_NOTES_FOR_INVERSIONS = 4

    /** Null if the chord name couldn't be understood */
    fun voicings(chordName: String): List<PianoChordVoicing>? {
        val notes = notes(chordName) ?: return null
        val bassPitchClass = notes.bass

        val chordOffset = if (bassPitchClass != null) 12 else 0
        val rootPosition = notes.intervals.map { it + notes.root + chordOffset }.sorted()

        val inversionCount = if (rootPosition.size <= MAX_NOTES_FOR_INVERSIONS) rootPosition.size else 1
        val voicings = (0 until inversionCount).map { inversion ->
            var keys = (rootPosition.drop(inversion) + rootPosition.take(inversion).map { it + 12 }).sorted()
            if (bassPitchClass == null) {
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
     * [root] and [bass] (a slash chord's, or null) are pitch classes (C = 0); [intervals] are semitones
     * above the root, starting with 0 for the root.
     */
    internal class Notes(val root: Int, val bass: Int?, val intervals: List<Int>) {
        /** Every pitch class in the chord, including the bass note */
        val pitchClasses: Set<Int> get() = (intervals.map { (root + it) % 12 } + listOfNotNull(bass)).toSet()
    }

    /** Null if the name couldn't be understood */
    internal fun notes(chordName: String): Notes? {
        // tabs mark a chord with a trailing * to point to a note about it, which isn't part of its name
        val name = NoteNames.withLetters(chordName.trim()).trimEnd('*').replace("6/9", "69")
        // a slash before a number adds to the chord (Em7/9, Cadd9/#11), so only one before anything else is a bass note's
        val slashIndex = name.indices.firstOrNull { name[it] == '/' && !ADDED_AFTER_SLASH.matchesAt(name, it) } ?: -1
        val chordPart = if (slashIndex >= 0) name.substring(0, slashIndex) else name

        val bassPitchClass = if (slashIndex >= 0) {
            val (pitchClass, length) = NoteNames.noteAt(name, slashIndex + 1) ?: return null
            if (slashIndex + 1 + length != name.length) return null
            pitchClass
        } else {
            null
        }

        val (rootPitchClass, rootLength) = NoteNames.noteAt(chordPart) ?: return null
        val intervals = parseIntervals(chordPart.substring(rootLength)) ?: return null
        return Notes(rootPitchClass, bassPitchClass, intervals)
    }

    /** [key] is a semitone index from the C at the left edge of the keyboard */
    fun noteName(key: Int, useFlats: Boolean): String = NoteNames.name(key.mod(12), useFlats)

    /** Semitones above the root, starting with 0 for the root, or null if the suffix couldn't be understood */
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

        fun seventhInterval(major: Boolean) = when {
            major -> 11
            diminished -> 9
            else -> 10
        }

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

        // the semitones above the root of a number after "add" or a slash, or null if chords don't add it
        fun addedInterval(number: Int?): Int? = when (number) {
            2 -> 2
            4 -> 5
            6, 13 -> 9
            9 -> 14
            11 -> 17
            else -> null
        }

        // A number too long for an Int is returned as -1, so it's rejected like any other unknown number
        // (as the web's port does) instead of looking like no number at all
        fun readNumber(): Int? {
            val digits = suffix.drop(i).takeWhile { it.isAsciiDigit() }
            if (digits.isEmpty()) return null
            i += digits.length
            return digits.toIntOrNull() ?: -1
        }

        // "ma" only counts before a number (Cma7), or Cmadd9 would be read as major
        fun atMa() = (at("ma") || at("MA")) && suffix.getOrNull(i + 2)?.isAsciiDigit() == true

        val majorPrefixes = listOf("major", "Major", "maj", "Maj", "MAJ", "Ma", "M", "Δ", "^")
        when {
            atMa() || majorPrefixes.any { at(it) } -> { /* major extension, handled in the loop */ }
            at("minor") -> { third = 3; i += 5 }
            at("min") -> { third = 3; i += 3 }
            at("mi") -> { third = 3; i += 2 }
            at("m") || at("-") -> { third = 3; i += 1 }
            at("dim") -> { third = 3; fifth = 6; diminished = true; i += 3 }
            at("°") || at("º") || at("o") -> { third = 3; fifth = 6; diminished = true; i += 1 }
            at("ø") -> { third = 3; fifth = 6; seventh = 10; i += 1 }
            at("aug") || at("Aug") -> { fifth = 8; i += 3 }
            // C+7 is Caug7. C+5 is read in the loop.
            at("+") && suffix.drop(i + 1).takeWhile { it.isAsciiDigit() }.let { it.isEmpty() || it in AUGMENTED_EXTENSIONS } -> { fifth = 8; i += 1 }
        }

        while (i < suffix.length) {
            when {
                at("add") || at("Add") -> {
                    i += 3
                    val shift = when {
                        at("b") -> -1
                        at("#") -> 1
                        else -> 0
                    }
                    if (shift != 0) i += 1
                    extras.add((addedInterval(readNumber()) ?: return null) + shift)
                }
                at("/") -> {
                    i += 1
                    // an altered number (the #11 of Cadd9/#11) is read as it is without the slash
                    if (suffix.getOrNull(i)?.isAsciiDigit() == true) extras.add(addedInterval(readNumber()) ?: return null)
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
                !hasExtension && (atMa() || majorPrefixes.any { at(it) }) -> {
                    val isDelta = at("Δ") || at("^")
                    i += if (atMa()) 2 else majorPrefixes.first { at(it) }.length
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
                    // a major seventh is also written after its number (C7M)
                    val major = at("M")
                    if (major) i += 1
                    if (!applyExtension(number, major)) return null
                }
                at("b") || at("-") || at("#") || at("+") -> {
                    val sign = suffix[i]
                    val flat = sign == 'b' || sign == '-'
                    i += 1
                    when (readNumber()) {
                        5 -> fifth = if (flat) 6 else 8
                        9 -> extras.add(if (flat) 13 else 15)
                        11 -> extras.add(if (flat) 16 else 18)
                        13 -> extras.add(if (flat) 20 else 22)
                        // a trailing + means augmented; a trailing # is a misplaced sharp (Fm# for F#m)
                        null -> if (sign == '+') fifth = 8 else return null
                        else -> return null
                    }
                }
                at("aug") -> { fifth = 8; i += 3 }
                else -> return null
            }
        }

        val intervals = listOfNotNull(0, third, fifth, seventh) + extras
        return intervals.distinctBy { it % 12 }
    }

    /** Only 0-9 are digits in chord names, as in the web's port, so other scripts' digits aren't read as numbers */
    private fun Char.isAsciiDigit() = this in '0'..'9'

    /** A slash with a number a chord adds after it, altered or not, as in C7/9 and Cadd9/#11 */
    private val ADDED_AFTER_SLASH = Regex("/[#b+-]?[0-9]")

    /** The extensions an augmented chord's + can come right before, as in C+7 */
    private val AUGMENTED_EXTENSIONS = setOf("7", "9", "11", "13")
}
