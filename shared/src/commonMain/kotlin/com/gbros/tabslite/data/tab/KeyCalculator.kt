package com.gbros.tabslite.data.tab

import com.gbros.tabslite.data.chord.Chord
import com.gbros.tabslite.data.chord.ChordQuality
import com.gbros.tabslite.data.chord.ChordSimplifier
import com.gbros.tabslite.data.chord.NoteNames

/** A major or minor key */
data class MusicalKey(
    /** The key's note, in half steps above C from 0 to 11 */
    val pitchClass: Int,
    /** Whether it's a minor key rather than a major one */
    val isMinor: Boolean,
) {
    /** The minor key with the same notes as this major one, or the other way around */
    val relative: MusicalKey get() = MusicalKey((pitchClass + if (isMinor) 3 else -3).mod(OCTAVE), !isMinor)

    /** The key's note in English, without whether it's minor */
    fun note(useFlats: Boolean): String = NoteNames.name(pitchClass, useFlats)

    /** This key [halfSteps] higher, or lower if negative */
    operator fun plus(halfSteps: Int): MusicalKey = copy(pitchClass = (pitchClass + halfSteps).mod(OCTAVE))

    /** Whether this is [other] or its [relative], which have the same notes */
    fun hasSameNotesAs(other: MusicalKey): Boolean = this == other || this == other.relative

    companion object {
        /** Half steps in an octave */
        private const val OCTAVE = 12

        /** What can follow the note in the name of a minor key, in lowercase */
        private val MINOR = setOf("m", "min", "minor")
        /** What can follow the note in the name of a major key, in lowercase */
        private val MAJOR = setOf("", "maj", "major")

        /** Every major and minor key */
        val ALL: List<MusicalKey> = (0 until OCTAVE).flatMap { listOf(MusicalKey(it, isMinor = false), MusicalKey(it, isMinor = true)) }

        /** The key a tab calls [name] (such as Bb or F#m), or null if it isn't a major or minor key */
        fun parse(name: String): MusicalKey? {
            val english = Chord.transposeChord(name.trim(), 0, useFlats = true)
            val (pitchClass, length) = NoteNames.noteAt(english) ?: return null
            return when (english.substring(length).trim().lowercase()) {
                in MINOR -> MusicalKey(pitchClass, isMinor = true)
                in MAJOR -> MusicalKey(pitchClass, isMinor = false)
                else -> null
            }
        }
    }
}

/** The keys a song's chords fit, worked out from how often each is played */
class ChordKeys private constructor(
    /** How well each key fits, the best first */
    private val ranked: List<Fit>,
    /** Whether there are too few different chords to be sure */
    val isGuess: Boolean,
) {
    /** How well the chords fit [key] */
    private class Fit(
        val key: MusicalKey,
        /** The share of the chords played that belong to the key, from 0 to 1 */
        val belonging: Double,
        /** [belonging], and more the more the song treats the key's own chord as home */
        val total: Double,
    )

    /** The key the chords fit best */
    val best: MusicalKey get() = ranked.first().key

    /** Up to [MOST_OTHERS] keys the chords fit nearly as well as [best]; usually empty */
    val others: List<MusicalKey> get() = ranked.drop(1).takeWhile { ranked.first().total - it.total <= CLOSE }.take(MOST_OTHERS).map { it.key }

    /** How much worse than [best] the chords fit [key], or its relative if they fit that better */
    fun gapTo(key: MusicalKey): Double = ranked.first().total - ranked.first { it.key.hasSameNotesAs(key) }.total

    /** Whether the chords clearly aren't in [key], nor in its relative */
    fun ruleOut(key: MusicalKey): Boolean =
        !isGuess && gapTo(key) >= CLEARLY_WORSE && ranked.first().belonging - ranked.first { it.key.hasSameNotesAs(key) }.belonging >= CLEARLY_FEWER

    /** What of a chord tells its key; [isMinor] is null for one that's neither, such as a power or sus chord */
    private data class Played(val root: Int, val isMinor: Boolean?, val isDim: Boolean) {
        /** Whether this can be the home chord of [key] */
        fun isHomeOf(key: MusicalKey): Boolean = root == key.pitchClass && !isDim && (isMinor ?: key.isMinor) == key.isMinor
    }

    companion object {
        /** The most keys in [others] */
        private const val MOST_OTHERS = 2
        /** A [Fit.total] this close to the best one is as likely */
        private const val CLOSE = 0.12
        /** Fewer different chords than this fit too many keys */
        private const val ENOUGH_CHORDS = 3

        // set so that, of 131 tabs of well-known songs, only the 5 whose key looks wrong are ruled out
        /** How far below the best [Fit.total] a key is ruled out */
        private const val CLEARLY_WORSE = 0.3
        /** How far below the best [Fit.belonging] a key is ruled out: chords that all belong to two keys rule out neither */
        private const val CLEARLY_FEWER = 0.12

        /** What the home chord adds each time it's played, as songs return to it */
        private const val HOME = 0.2
        /** What the home chord adds as the first chord */
        private const val HOME_FIRST = 0.1
        /** What the home chord adds as the last chord */
        private const val HOME_LAST = 0.15
        /** How much a chord songs often borrow from outside the key belongs */
        private const val BORROWED = 0.3
        /** How much a minor key's major fifth chord belongs, like E in A minor; its relative major doesn't have it */
        private const val MINOR_KEY_FIFTH = 0.8

        /** Half steps from a major key's note to its major chords */
        private val MAJOR_CHORDS = setOf(0, 5, 7)
        /** Half steps from a major key's note to its minor chords */
        private val MINOR_CHORDS = setOf(2, 4, 9)
        /** Half steps from a major key's note to its diminished chord */
        private const val DIM_CHORD = 11
        /** Half steps from a major key's note to the major chords it often borrows */
        private val BORROWED_MAJOR_CHORDS = setOf(2, 4, 10)
        /** Half steps from a major key's note to the minor chord it often borrows */
        private const val BORROWED_MINOR_CHORD = 5

        /** The keys the chords in [content] fit, or null if it has none */
        fun of(content: String): ChordKeys? {
            val played = TabMarkupSyntax.CHORD_TAG.findAll(content).mapNotNull { played(it.groupValues[1]) }.toList()
            if (played.isEmpty()) return null
            val counts = played.groupingBy { it }.eachCount()
            val fits = MusicalKey.ALL.map { key ->
                val belonging = counts.entries.sumOf { (chord, times) -> belonging(chord, key) * times } / played.size
                val home = counts.entries.sumOf { (chord, times) -> if (chord.isHomeOf(key)) times else 0 }.toDouble() / played.size
                val total = belonging + home * HOME +
                    (if (played.first().isHomeOf(key)) HOME_FIRST else 0.0) + (if (played.last().isHomeOf(key)) HOME_LAST else 0.0)
                Fit(key, belonging, total)
            }
            return ChordKeys(fits.sortedByDescending { it.total }, isGuess = counts.size < ENOUGH_CHORDS)
        }

        /** [chord] as it counts towards a key, or null if it isn't a chord */
        private fun played(chord: String): Played? {
            val parsed = ChordSimplifier.parse(Chord.transposeChord(chord.trim(), 0, useFlats = true)) ?: return null
            val root = NoteNames.noteAt(parsed.root)?.first ?: return null
            return when (parsed.quality) {
                ChordQuality.MAJOR, ChordQuality.DOM7, ChordQuality.MAJ7, ChordQuality.SIX, ChordQuality.ADD9 -> Played(root, isMinor = false, isDim = false)
                ChordQuality.MINOR, ChordQuality.MIN7, ChordQuality.MINOR_SIX, ChordQuality.MIN_MAJ7 -> Played(root, isMinor = true, isDim = false)
                ChordQuality.DIM, ChordQuality.DIM7, ChordQuality.HALF_DIM -> Played(root, isMinor = null, isDim = true)
                ChordQuality.SUS2, ChordQuality.SUS4, ChordQuality.SEVEN_SUS4, ChordQuality.POWER, ChordQuality.AUG -> Played(root, isMinor = null, isDim = false)
            }
        }

        /** How much [chord] belongs to [key], from 0 to 1 */
        private fun belonging(chord: Played, key: MusicalKey): Double {
            val major = if (key.isMinor) key.relative else key
            val steps = (chord.root - major.pitchClass).mod(12)
            return when {
                chord.isDim -> if (steps == DIM_CHORD) 1.0 else 0.0
                steps in MAJOR_CHORDS && chord.isMinor != true -> 1.0
                steps in MINOR_CHORDS && chord.isMinor != false -> 1.0
                key.isMinor && chord.isMinor == false && (chord.root - key.pitchClass).mod(12) == 7 -> MINOR_KEY_FIFTH
                chord.isMinor == false && steps in BORROWED_MAJOR_CHORDS -> BORROWED
                chord.isMinor == true && steps == BORROWED_MINOR_CHORD -> BORROWED
                else -> 0.0
            }
        }
    }
}

/** Works out which key a tab is played and heard in, with any capo */
class KeyCalculator private constructor(
    /** The key the tab says it's in, or null if it doesn't */
    val written: MusicalKey?,
    /** The tab's own capo fret, or 0 */
    val tabCapo: Int,
    /** Half steps the tab is transposed by */
    val transpose: Int,
    /** The tab's chords as transposed, each once, the most played first; empty if it has none */
    val chords: List<String>,
    /** Whether keys are named with flats rather than sharps */
    val useFlats: Boolean,
    /** The keys the tab's chords fit as it's written, or null if it has no chords */
    private val fits: ChordKeys?,
    /** The key of the chord shapes as the tab is written, before transposing */
    private val writtenShapes: MusicalKey,
    /** Whether the chords clearly aren't in [written], which the results then ignore */
    val isWrittenKeyWrong: Boolean,
) {
    /** The key the chords fit best as the tab is written, or null if it has none */
    val writtenChordsKey: MusicalKey? get() = fits?.best

    /** The keys the transposed chords fit, the best first; empty if the tab has none */
    val chordsKeys: List<MusicalKey> get() = fits?.let { listOf(it.best) + it.others }.orEmpty().map { it + transpose }

    /** Whether there are too few different chords to be sure of [chordsKeys] */
    val isGuess: Boolean get() = fits?.isGuess == true

    /** The key of the chord shapes to play, transposed */
    val shapes: MusicalKey get() = writtenShapes + transpose

    /** The fret from 0 (no capo) to 11 where a capo makes the transposed tab sound as it does untransposed with its own capo */
    val capoForOriginalKey: Int get() = (tabCapo - transpose).mod(12)

    /** The key heard when [shapes] are played with a capo on fret [capo] */
    fun sounding(capo: Int): MusicalKey = shapes + capo

    companion object {
        /**
         * For a tab with this [content] that says it's in [key] (blank if it doesn't) with a capo on [capo], shown
         * [transpose] half steps away. Null if it has neither a key nor chords.
         */
        fun of(content: String, key: String, capo: Int, transpose: Int, useFlats: Boolean): KeyCalculator? {
            val written = MusicalKey.parse(key)
            val fits = ChordKeys.of(content)
            // with a capo, most tabs say the key that's heard but some say the shapes' key, so the chords decide which
            val readings = written?.let { listOf(it + -capo, it) }.orEmpty()
            val reading = if (fits == null) readings.firstOrNull() else readings.minByOrNull(fits::gapTo)
            val isWrong = fits != null && readings.isNotEmpty() && readings.all(fits::ruleOut)
            val shapes = reading?.takeIf { !isWrong } ?: fits?.best ?: return null
            val chords = TabMarkupSyntax.CHORD_TAG.findAll(content).map { it.groupValues[1] }
                .filter { ChordSimplifier.parse(Chord.transposeChord(it, 0, useFlats)) != null }
                .groupingBy { Chord.transposeChord(it, transpose, useFlats) }.eachCount()
                .entries.sortedByDescending { it.value }.map { it.key }
            return KeyCalculator(written, capo, transpose, chords, useFlats, fits, shapes, isWrong)
        }
    }
}
