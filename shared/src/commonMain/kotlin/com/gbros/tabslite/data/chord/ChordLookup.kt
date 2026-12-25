package com.gbros.tabslite.data.chord

/**
 * The server has shapes for a fixed list of chord kinds, each under one spelling. Ported to the web
 * as `chordLookup.ts`; keep the two, and the backend's `functions/src/chords/chordName.ts`, in step.
 */
object ChordLookup {
    /** The kinds the server has both plain and over every bass note, most useful first */
    private val KINDS_WITH_BASS = listOf(
        "", "m", "7", "m7", "maj7", "sus4", "sus2", "6", "m6", "add9", "9", "m9", "maj9", "7sus4",
        "dim", "dim7", "m7b5", "aug", "aug7", "11", "13", "5",
    )

    /** The kinds the server only has plain and over their own notes and the minor 7th, most useful first */
    private val RARER_KINDS = listOf(
        "madd9", "7sus2", "9sus4", "13sus4", "maj7sus2", "maj7sus4", "6/9", "add11", "m(maj7)", "m11", "m13", "maj11", "maj13",
        "6sus2", "6sus4", "m6/9", "madd11", "m7add11", "7add11", "add#11", "6#11", "add9add11", "add9#11", "m(maj9)", "m(maj13)",
        "m#5", "m7#5", "addb6", "6add11", "7#9b13", "7#5b9",
        "(b5)", "7b5", "7b9", "7#9", "7#11", "7b13", "maj7b5", "maj7#5", "maj7#11",
    )

    /** Every kind the server has shapes for: [KINDS_WITH_BASS], then [RARER_KINDS] */
    internal val KINDS: List<String> = KINDS_WITH_BASS + RARER_KINDS

    /** In semitones above the root */
    private val notesByKind: Map<String, Set<Int>> by lazy { KINDS.associateWith { kind -> intervals(PianoChord.notes("C$kind")!!) } }

    /** Kinds that are looked up as another: a 13th's shapes don't need its 9th, which is all these leave out */
    private val SAME_SHAPES = mapOf("7add13" to "13", "m7add13" to "m13", "maj7add13" to "maj13")

    /** Each kind in [notesByKind], keyed by its notes, and those of [SAME_SHAPES] */
    private val kindByNotes: Map<Set<Int>, String> by lazy {
        notesByKind.entries.associate { (kind, notes) -> notes to kind } +
            SAME_SHAPES.entries.associate { (written, kind) -> intervals(PianoChord.notes("C$written")!!) to kind }
    }

    /** A chord name's root and bass, with plain # and b (bass null unless it differs from the root), and its notes */
    private class Parsed(val root: String, val bass: String?, val notes: PianoChord.Notes) {
        /** The chord's notes in semitones above the root, within one octave */
        val intervals = intervals(notes)
        /** The server's kind with exactly these [intervals], or null if it has none */
        val kind = kindByNotes[intervals]
    }

    /** [notes] in semitones above the root, within one octave */
    private fun intervals(notes: PianoChord.Notes): Set<Int> = notes.intervals.map { it % 12 }.toSet()

    /** A chord the server has no kind for is looked up as it's written. */
    fun lookupName(chord: String): String {
        val parsed = parse(chord) ?: return chord.trim()
        val kind = parsed.kind ?: return chord.trim()
        return parsed.root + kind + (parsed.bass?.let { "/$it" } ?: "")
    }

    /**
     * Whether [chord] could be one chord's name, so that having no shapes for it is worth reporting: tabs also mark
     * several chords at once, or "no chord" (N.C.)
     */
    fun mayBeChord(chord: String): Boolean = chord.trim().let { name -> name.none { it.isWhitespace() } && !NO_CHORD.matches(name) }

    /** How tabs write that no chord is played */
    private val NO_CHORD = Regex("N\\.?C\\.?", RegexOption.IGNORE_CASE)

    /** Simpler chords to show when there are no shapes for [chord], best first; empty if it isn't a chord name. */
    fun simplerNames(chord: String): List<String> {
        val names = mutableListOf<String>()
        parse(chord)?.let { parsed ->
            parsed.kind?.let { names += parsed.root + it }
            val third = parsed.notes.intervals.getOrNull(1)
            names += notesByKind.entries
                .filter { (_, notes) -> notes.size < parsed.intervals.size && parsed.intervals.containsAll(notes) }
                // the sort is stable, so equally good ones stay in the order of KINDS
                .sortedWith(compareByDescending<Map.Entry<String, Set<Int>>> { it.value.size }.thenByDescending { third in it.value })
                .map { parsed.root + it.key }
        }
        ChordSimplifier.parse(chord)?.let { simplified ->
            names += generateSequence(simplified.quality) { it.fallback }.map { lookupName(simplified.root + it.suffix) }
        }
        return names.distinct() - lookupName(chord)
    }

    /** [chord]'s parts, or null if it isn't a chord name */
    private fun parse(chord: String): Parsed? {
        val name = NoteNames.withLetters(chord.trim())
        val notes = PianoChord.notes(name) ?: return null
        val root = noteName(name, 0) ?: return null
        val bass = if (notes.bass == null || notes.bass == notes.root) null else noteName(name, name.lastIndexOf('/') + 1)
        return Parsed(root, bass, notes)
    }

    /** With the plain # and b the server uses */
    private fun noteName(text: String, start: Int): String? = NoteNames.noteAt(text, start)?.let { (_, length) ->
        text.substring(start, start + length).replace('♯', '#').replace('♭', 'b')
    }
}
