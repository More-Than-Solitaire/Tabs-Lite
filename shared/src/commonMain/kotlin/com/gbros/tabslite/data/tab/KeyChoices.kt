package com.gbros.tabslite.data.tab

import com.gbros.tabslite.data.chord.Chord
import com.gbros.tabslite.data.chord.ChordProfile
import com.gbros.tabslite.data.chord.ChordQuality
import com.gbros.tabslite.data.chord.ChordSimplifier
import com.gbros.tabslite.data.chord.NoteNames
import kotlin.math.abs

/** A key a tab can be transposed to. Chord and key names are English. */
data class KeyChoice(
    /** Half steps from how the tab is written */
    val transpose: Int,
    /** The key's name, or blank if the tab doesn't say its key */
    val key: String,
    /** The tab's chords in this key, each once, most played first */
    val chords: List<String>,
    /** Those of [chords] without an easy open shape on a guitar in standard tuning */
    val harderChords: List<String>,
    /** The fret from 0 (no capo) to 11 where a capo makes this sound in the tab's original key */
    val capo: Int,
) {
    /** Whether this and [other] are the same number of half steps from the written key, or whole octaves apart */
    fun isSameKeyAs(other: KeyChoice): Boolean = (transpose - other.transpose).mod(12) == 0
}

/** The key a tab is shown in, and the keys that are easier to play it in */
data class KeyChoices(
    /** The key the tab is written in; its capo is the tab's own */
    val written: KeyChoice,
    /** The key the tab is shown in */
    val current: KeyChoice,
    /** Keys clearly easier than [written] on a guitar in standard tuning, the easiest first; can be empty */
    val easier: List<KeyChoice>,
    /** All twelve keys, from the lowest transposition to the highest */
    val every: List<KeyChoice>,
) {
    /** Whether the tab is shown in another key than it's written in */
    val isTransposed: Boolean get() = !current.isSameKeyAs(written)

    /** What to choose from: as written, the key shown if it's neither that nor in [easier], then [easier] */
    val all: List<KeyChoice> get() = listOf(written) + listOfNotNull(current.takeIf { shown -> (easier + written).none(shown::isSameKeyAs) }) + easier

    companion object {
        /** Half steps in an octave */
        private const val OCTAVE = 12
        /** The most keys in [easier] */
        private const val MOST_EASIER = 3
        /** Transposing further than this is the same key as transposing the other way */
        private val STEPS = -5..6

        /** How much easier than as written a key has to be, as a share of the chords played */
        private const val LEAST_IMPROVEMENT = 0.1
        /** What each half step away costs, so a key near the original wins over one that's barely easier */
        private const val COST_PER_STEP = 0.02
        /** The least a chord costs to count as harder; one without any easy shape costs 1 */
        private const val HARDER = 0.5
        /** F has an easier shape than a full barre, and beginners learn it early */
        private const val COST_OF_F = 0.75

        /** The roots with an easy open shape for each kind of chord; other kinds have none */
        private val OPEN_SHAPES: Map<ChordQuality, Set<Int>> = mapOf(
            ChordQuality.MAJOR to "C A G E D",
            ChordQuality.MINOR to "A E D",
            ChordQuality.DOM7 to "C A G E D B",
            ChordQuality.MIN7 to "A E D",
            ChordQuality.MAJ7 to "C A G E D F",
            ChordQuality.SUS4 to "C A G E D",
            ChordQuality.SUS2 to "C A G D",
            ChordQuality.SEVEN_SUS4 to "A G E D",
            ChordQuality.ADD9 to "C G D",
            ChordQuality.SIX to "C A G E D",
            ChordQuality.MINOR_SIX to "A E D",
        ).mapValues { (_, roots) -> roots.split(' ').mapNotNull { NoteNames.noteAt(it)?.first }.toSet() }

        /**
         * The keys for a tab with this [content], written in [key] (blank if unknown) with a capo on [capo], now shown
         * [transpose] half steps away with chords simplified to [simplify]. Null if it has no chords.
         */
        fun of(content: String, key: String, capo: Int, transpose: Int, useFlats: Boolean, simplify: ChordProfile?): KeyChoices? {
            val played = TabMarkupSyntax.CHORD_TAG.findAll(content).map { it.groupValues[1] }
                // transposing by nothing reads a German H as B
                .filter { ChordSimplifier.parse(Chord.transposeChord(it, 0, useFlats)) != null }
                .groupingBy { it }.eachCount()
            if (played.isEmpty()) return null
            val total = played.values.sum().toDouble()

            fun chordIn(steps: Int, chord: String): String {
                val transposed = Chord.transposeChord(chord, steps, useFlats)
                return simplify?.let { ChordSimplifier.simplify(transposed, it) } ?: transposed
            }
            fun choice(steps: Int): KeyChoice {
                val chords = played.entries.sortedByDescending { it.value }.map { chordIn(steps, it.key) }.distinct()
                return KeyChoice(
                    transpose = steps,
                    key = Chord.transposeChord(key.trim(), steps, useFlats),
                    chords = chords,
                    harderChords = chords.filter { cost(it) >= HARDER },
                    capo = (capo - steps).mod(OCTAVE),
                )
            }
            fun costOf(steps: Int): Double = played.entries.sumOf { (chord, times) -> cost(chordIn(steps, chord)) * times } / total

            val written = choice(0).copy(capo = capo)
            val mostCost = costOf(0) - LEAST_IMPROVEMENT
            val easier = STEPS.filter { it != 0 && TablatureTranspose.shift(content, it) == it }
                .associateWith(::costOf)
                .filterValues { it <= mostCost }
                .entries.sortedBy { (steps, cost) -> cost + abs(steps) * COST_PER_STEP }
                .take(MOST_EASIER)
                .map { choice(it.key) }
            return KeyChoices(written, if (transpose.mod(OCTAVE) == 0) written else choice(transpose), easier, STEPS.map { if (it == 0) written else choice(it) })
        }

        /** How hard [chord]'s easiest shape is, from 0 for an open one to 1; the bass of a slash chord doesn't count */
        private fun cost(chord: String): Double {
            val parsed = ChordSimplifier.parse(chord) ?: return 0.0
            val root = NoteNames.noteAt(parsed.root)?.first
            return when {
                // a power chord is the same two or three fingers anywhere
                parsed.quality == ChordQuality.POWER || root in OPEN_SHAPES[parsed.quality].orEmpty() -> 0.0
                parsed.quality == ChordQuality.MAJOR && parsed.root == "F" -> COST_OF_F
                else -> 1.0
            }
        }
    }
}
