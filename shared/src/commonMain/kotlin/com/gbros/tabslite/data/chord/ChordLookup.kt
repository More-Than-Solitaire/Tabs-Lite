package com.gbros.tabslite.data.chord

/**
 * Which names to look a chord up under on the server. The server has shapes for a fixed list of
 * chord kinds, each under one spelling, while tabs spell the same chord many ways (C7sus, C7sus4).
 *
 * Ported to the web as `chordLookup.ts`; keep the two, and the backend's list of kinds in
 * `functions/src/chords/chordName.ts`, in step.
 */
object ChordLookup {
    /** The kinds of chord the server has both plain and over every bass note, most useful first */
    private val KINDS_WITH_BASS = listOf(
        "", "m", "7", "m7", "maj7", "sus4", "sus2", "6", "m6", "add9", "9", "m9", "maj9", "7sus4",
        "dim", "dim7", "m7b5", "aug", "aug7", "11", "13", "5",
    )

    /** The kinds of chord the server only has without a separate bass note, most useful first */
    private val PLAIN_KINDS = listOf(
        "madd9", "7sus2", "9sus4", "13sus4", "maj7sus2", "maj7sus4", "6/9", "add11", "m(maj7)", "m11", "m13", "maj11", "maj13",
        "(b5)", "7b5", "7b9", "7#9", "7#11", "7b13", "maj7b5", "maj7#5", "maj7#11",
    )

    internal val KINDS: List<String> = KINDS_WITH_BASS + PLAIN_KINDS

    /** Each kind with its notes, in semitones above the root */
    private val notesByKind: Map<String, Set<Int>> by lazy { KINDS.associateWith { kind -> intervals(PianoChord.notes("C$kind")!!) } }

    private val kindByNotes: Map<Set<Int>, String> by lazy { notesByKind.entries.associate { (kind, notes) -> notes to kind } }

    private class Parsed(val root: String, val bass: String?, val notes: PianoChord.Notes) {
        val intervals = intervals(notes)
        val kind = kindByNotes[intervals]
    }

    private fun intervals(notes: PianoChord.Notes): Set<Int> = notes.intervals.map { it % 12 }.toSet()

    /**
     * The name the server has [chord]'s shapes under: the same root, notes and bass, spelled its way
     * (C7sus and C7sus4 are both C7sus4). A chord it has no kind for is looked up as it's written.
     */
    fun lookupName(chord: String): String {
        val parsed = parse(chord) ?: return chord.trim()
        val kind = parsed.kind ?: return chord.trim()
        return parsed.root + kind + (parsed.bass?.let { "/$it" } ?: "")
    }

    /**
     * Simpler chords to show when there are no shapes for [chord], best first: without its bass
     * note, then the biggest chords made only of its own notes (Amaj7sus2 → Asus2, C7#9b13 → C7#9),
     * then what simplifying chords would make it. Empty if it isn't a chord name.
     */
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

    private fun parse(chord: String): Parsed? {
        val name = chord.trim()
        val notes = PianoChord.notes(name) ?: return null
        val root = noteName(name, 0) ?: return null
        val bass = if (notes.bass == null || notes.bass == notes.root) null else noteName(name, name.lastIndexOf('/') + 1)
        return Parsed(root, bass, notes)
    }

    /** The note name at [start] in [text], with the plain # and b the server uses */
    private fun noteName(text: String, start: Int): String? = NoteNames.noteAt(text, start)?.let { (_, length) ->
        text.substring(start, start + length).replace('♯', '#').replace('♭', 'b')
    }
}
