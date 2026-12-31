package com.gbros.tabslite.data.chord

import kotlinx.serialization.Serializable

/** How common a [ChordQuality] is, which the app shows as a label */
enum class ChordCommonness { VERY_COMMON, COMMON, UNCOMMON, RARE }

/**
 * A chord whose kind isn't kept becomes its [fallback], and so on until it reaches a kept kind;
 * every chain ends at [MAJOR], which is always kept.
 */
enum class ChordQuality(val suffix: String, val fallback: ChordQuality?, val commonness: ChordCommonness) {
    MAJOR("", null, ChordCommonness.VERY_COMMON),
    MINOR("m", MAJOR, ChordCommonness.VERY_COMMON),
    DOM7("7", MAJOR, ChordCommonness.VERY_COMMON),
    MIN7("m7", MINOR, ChordCommonness.COMMON),
    MAJ7("maj7", MAJOR, ChordCommonness.COMMON),
    SUS4("sus4", MAJOR, ChordCommonness.COMMON),
    SUS2("sus2", MAJOR, ChordCommonness.COMMON),
    DIM("dim", MINOR, ChordCommonness.UNCOMMON),
    AUG("aug", MAJOR, ChordCommonness.RARE),
    POWER("5", MAJOR, ChordCommonness.COMMON),
    SIX("6", MAJOR, ChordCommonness.UNCOMMON),
    MINOR_SIX("m6", MINOR, ChordCommonness.RARE),
    ADD9("add9", MAJOR, ChordCommonness.COMMON),
    SEVEN_SUS4("7sus4", SUS4, ChordCommonness.UNCOMMON),
    MIN_MAJ7("m(maj7)", MINOR, ChordCommonness.RARE),
    DIM7("dim7", DIM, ChordCommonness.UNCOMMON),
    HALF_DIM("m7b5", MIN7, ChordCommonness.UNCOMMON),
}

/**
 * Extensions and alterations (G9 → G7, C7#9 → C7) are dropped unless [keepExtras]. With [removeRepeats],
 * a chord that simplifies to the same chord as the one before it on its line is removed (A Am → A).
 */
data class ChordProfile(
    /** The kinds of chord kept; the others become their [ChordQuality.fallback] */
    val kept: Set<ChordQuality>,
    /** Whether slash chords keep their bass note */
    val keepBass: Boolean,
    /** Whether extensions and alterations are kept */
    val keepExtras: Boolean = false,
    /** Whether a chord that simplifies to the same chord as the one before it on its line is removed */
    val removeRepeats: Boolean = true,
) {
    companion object {
        /** Every chord as written */
        val ORIGINAL = ChordProfile(ChordQuality.entries.toSet(), keepBass = true, keepExtras = true, removeRepeats = false)

        /** Major and minor chords */
        private val MAJORS_AND_MINORS = setOf(ChordQuality.MAJOR, ChordQuality.MINOR)
        /** Majors, minors, 7, m7, sus4 and 7sus4 chords */
        private val UP_TO_SEVENTHS = MAJORS_AND_MINORS +
            setOf(ChordQuality.DOM7, ChordQuality.MIN7, ChordQuality.SUS4, ChordQuality.SEVEN_SUS4)

        /**
         * What each level of the simplify slider keeps: majors only, then minors too, then 7, m7, sus4
         * and 7sus4, then slash bass notes, then everything
         */
        private val LEVELS = listOf(
            ChordProfile(setOf(ChordQuality.MAJOR), keepBass = false),
            ChordProfile(MAJORS_AND_MINORS, keepBass = false),
            ChordProfile(UP_TO_SEVENTHS, keepBass = false),
            ChordProfile(UP_TO_SEVENTHS, keepBass = true),
            ORIGINAL,
        )

        /** The last level of the simplify slider, which starts at 0 (beginner) */
        val ORIGINAL_LEVEL: Int = LEVELS.lastIndex

        /** A level that doesn't exist keeps everything. */
        fun forLevel(level: Int): ChordProfile = LEVELS.getOrElse(level) { ORIGINAL }

        /** Null means every chord as written. */
        fun effective(level: Int, customization: ChordCustomization?): ChordProfile? {
            val base = forLevel(level)
            val profile = customization?.applyTo(base) ?: base
            return profile.takeIf { it != ORIGINAL }
        }
    }
}

/** Changes to the chords a level of the simplify slider keeps. Moving the slider clears them. */
@Serializable
data class ChordCustomization(
    /** Kinds kept on top of what the level keeps */
    val added: Set<ChordQuality> = emptySet(),
    /** Kinds not kept even if the level keeps them ([ChordQuality.MAJOR] is always kept) */
    val removed: Set<ChordQuality> = emptySet(),
    /** Null to do what the slider level does */
    val keepBass: Boolean? = null,
    /** Null to do what the slider level does (only every chord as written keeps them) */
    val keepRepeats: Boolean? = null,
    /**
     * Null to do what the slider level does. Set when changes to every chord move the slider down,
     * so G9 stays G9.
     */
    val keepExtras: Boolean? = null,
) {
    /** [base] with these changes, always keeping [ChordQuality.MAJOR] */
    fun applyTo(base: ChordProfile): ChordProfile {
        val kept = base.kept + added - removed + ChordQuality.MAJOR
        val keepBass = keepBass ?: base.keepBass
        val keepExtras = keepExtras ?: base.keepExtras
        val removeRepeats = keepRepeats?.not() ?: base.removeRepeats
        return base.copy(kept = kept, keepBass = keepBass, keepExtras = keepExtras, removeRepeats = removeRepeats)
    }

    /** Whether these change what slider [level] keeps, so it's shown as custom */
    fun changes(level: Int): Boolean = applyTo(ChordProfile.forLevel(level)) != ChordProfile.forLevel(level)

    /** These changes, with [quality] kept or not */
    fun withQuality(quality: ChordQuality, keep: Boolean): ChordCustomization =
        if (keep) copy(added = added + quality, removed = removed - quality)
        else copy(added = added - quality, removed = removed + quality)

    /**
     * The slider moves to the highest level whose chords and bass notes are all still kept, and the
     * changes become what's kept on top of it.
     */
    fun normalize(level: Int): Pair<Int, ChordCustomization> {
        val profile = applyTo(ChordProfile.forLevel(level))
        val newLevel = (ChordProfile.ORIGINAL_LEVEL downTo 0).first { candidate ->
            val base = ChordProfile.forLevel(candidate)
            profile.kept.containsAll(base.kept) && (profile.keepBass || !base.keepBass)
        }
        val base = ChordProfile.forLevel(newLevel)
        // when the chords and bass notes are exactly a level's, it's that level, extensions and all
        val exact = profile.kept == base.kept && profile.keepBass == base.keepBass
        return newLevel to ChordCustomization(
            added = profile.kept - base.kept,
            keepBass = profile.keepBass.takeIf { it != base.keepBass },
            keepRepeats = (!profile.removeRepeats).takeIf { profile.removeRepeats != base.removeRepeats },
            keepExtras = if (exact) null else profile.keepExtras.takeIf { it != base.keepExtras },
        )
    }
}

/** Rewrites chord names with simpler chords, e.g. D7/G → D */
object ChordSimplifier {
    /**
     * [exact] is false when the name has more than its [quality] says (extensions, alterations,
     * added notes), which simplifying drops.
     */
    data class ParsedChord(val root: String, val suffix: String, val quality: ChordQuality, val bass: String?, val exact: Boolean)

    /** Names that aren't chords (N.C., text) are returned as they are. */
    fun simplify(chord: String, profile: ChordProfile): String {
        val parsed = parse(chord) ?: return chord
        var quality = parsed.quality
        while (quality !in profile.kept) quality = quality.fallback ?: break
        val bass = parsed.bass?.takeIf { profile.keepBass }
        val asWritten = quality == parsed.quality && (parsed.exact || profile.keepExtras)
        if (asWritten && bass == parsed.bass) return chord
        return parsed.root + (if (asWritten) parsed.suffix else quality.suffix) + (bass?.let { "/$it" } ?: "")
    }

    /** Null if [chord] isn't a chord name this understands */
    fun parse(chord: String): ParsedChord? {
        val name = chord.trim()
        val root = noteAt(name) ?: return null
        var suffix = name.substring(root.length)
        var bass: String? = null
        val slash = suffix.lastIndexOf('/')
        if (slash >= 0) {
            val after = suffix.substring(slash + 1).trim()
            if (after.isNotEmpty() && noteAt(after)?.length == after.length) {
                bass = after
                suffix = suffix.substring(0, slash)
            }
        }
        val (quality, exact) = classify(suffix) ?: return null
        return ParsedChord(root, suffix, quality, bass, exact)
    }

    /** The note name (C, F#, Bb) at the start of [text], or null if it doesn't start with one */
    private fun noteAt(text: String): String? = NoteNames.noteAt(text)?.let { (_, length) -> text.substring(0, length) }

    /** The basic chord [classify] reads from a suffix ([Power] for a 5 chord) */
    private enum class Triad { Major, Minor, Dim, HalfDim, Aug, Power }

    /** What says that the number after it is a half step up or down */
    private val ALTERATIONS = setOf('#', 'b', '+', '-')

    /** The kind of chord [suffix] describes, and whether it describes nothing more */
    private fun classify(suffix: String): Pair<ChordQuality, Boolean>? {
        val s = suffix.filterNot { it == '(' || it == ')' || it == ' ' || it == ',' }
        var i = 0
        fun eat(length: Int): Boolean {
            i += length
            return length > 0
        }
        fun eat(spellings: List<String>): Boolean = eat(ChordSpellings.lengthAt(spellings, s, i))
        fun eat(vararg tokens: String): Boolean = eat(tokens.asList())
        fun eatMajor(): Boolean = eat(ChordSpellings.majorLength(s, i))
        // a number too long for an Int (e.g. "C99999999999") means this isn't a chord
        var tooLong = false
        fun number(): Int? {
            val start = i
            while (i < s.length && s[i].isDigit()) i++
            if (i == start) return null
            return s.substring(start, i).toIntOrNull().also { if (it == null) tooLong = true }
        }

        var triad = Triad.Major
        var majorSeventh = false
        var extension: Int? = null  // 7, 9, 11 or 13
        var six = false
        var sus: Int? = null
        var add9 = false
        var flatFive = false
        var extras = false  // anything the chord kind doesn't say

        when {
            eatMajor() -> majorSeventh = true
            eat(ChordSpellings.MINOR) -> triad = Triad.Minor
            eat(ChordSpellings.DIMINISHED) -> triad = Triad.Dim
            eat(ChordSpellings.HALF_DIMINISHED) -> triad = Triad.HalfDim
            eat(ChordSpellings.AUGMENTED) || eat("+") -> triad = Triad.Aug
        }
        // a minor chord's major seventh: m(maj7), mM7
        if (triad == Triad.Minor && eatMajor()) majorSeventh = true

        while (i < s.length) {
            when {
                s[i].isDigit() -> when (val n = number()) {
                    7, 9, 11, 13 -> if (extension == null) {
                        extension = n
                        if (n != 7) extras = true
                    } else extras = true
                    6 -> six = true
                    69 -> { six = true; extras = true }
                    5 -> if (triad == Triad.Major && !majorSeventh && extension == null && !six && i == s.length) triad = Triad.Power else extras = true
                    2 -> add9 = true
                    4 -> sus = 4
                    else -> return null
                }
                eat("sus") -> sus = number() ?: 4
                eat(ChordSpellings.ADDED) -> {
                    val altered = eat("b", "#")
                    val n = number() ?: return null
                    if (!altered && (n == 9 || n == 2)) add9 = true else extras = true
                }
                eat("no", "omit") -> { number() ?: return null; extras = true }
                eat("alt") || eat("aug") -> extras = true
                eatMajor() -> { majorSeventh = true; if (s.getOrNull(i)?.isDigit() != true) extension = extension ?: 7 }
                eat("b", "-", "♭") -> {
                    val n = number() ?: return null
                    if (n == 5) flatFive = true else extras = true
                }
                eat("#", "♯") -> { number() ?: return null; extras = true }
                // without a number it means augmented (C7+)
                eat("+") -> { number(); extras = true }
                eat("/") -> when {
                    s.getOrNull(i)?.isDigit() == true -> { number(); extras = true }  // 6/9
                    // an altered number (the #11 of Cadd9/#11) is read as it is without the slash
                    s.getOrNull(i) !in ALTERATIONS || s.getOrNull(i + 1)?.isDigit() != true -> return null
                }
                else -> return null
            }
        }
        if (tooLong) return null

        if (majorSeventh && triad == Triad.Major && extension == null && !six) {
            // "Cmaj" and "CM" are plain major chords; "CΔ" and "C^" are major sevenths
            if (s.startsWith("Δ") || s.startsWith("^")) extension = 7
        }
        if (add9 && (extension != null || six || sus != null || triad != Triad.Major)) extras = true

        val quality = when {
            triad == Triad.HalfDim -> ChordQuality.HALF_DIM
            triad == Triad.Minor && extension != null && flatFive -> ChordQuality.HALF_DIM
            triad == Triad.Dim -> if (extension != null) ChordQuality.DIM7 else ChordQuality.DIM
            triad == Triad.Aug -> when {
                extension == null -> ChordQuality.AUG
                majorSeventh -> ChordQuality.MAJ7
                else -> ChordQuality.DOM7
            }
            sus != null -> when {
                extension != null -> ChordQuality.SEVEN_SUS4
                sus == 2 -> ChordQuality.SUS2
                else -> ChordQuality.SUS4
            }
            triad == Triad.Minor -> when {
                majorSeventh && extension != null -> ChordQuality.MIN_MAJ7
                extension != null -> ChordQuality.MIN7
                six -> ChordQuality.MINOR_SIX
                else -> ChordQuality.MINOR
            }
            triad == Triad.Power -> ChordQuality.POWER
            extension != null -> if (majorSeventh) ChordQuality.MAJ7 else ChordQuality.DOM7
            six -> ChordQuality.SIX
            add9 -> ChordQuality.ADD9
            else -> ChordQuality.MAJOR
        }
        if (flatFive && quality != ChordQuality.HALF_DIM) extras = true
        if (triad == Triad.Aug && quality != ChordQuality.AUG) extras = true  // C+7 is more than a C7
        if (sus == 2 && quality == ChordQuality.SEVEN_SUS4) extras = true
        if (six && quality !in setOf(ChordQuality.SIX, ChordQuality.MINOR_SIX)) extras = true
        return quality to !extras
    }
}
