package com.gbros.tabslite.data.chord

import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlin.test.Test

/** Tests of [ChordSimplifier] */
class ChordSimplifierTest {
    /** Chords of many kinds, some with a slash bass, for each level to simplify */
    private val chords = listOf("D7/G", "Am7", "Bdim", "Caug", "Dsus4/F#", "Dsus2", "Cmaj7", "Cmaj9", "Em7b5", "G9", "G13", "F#m11/C#", "C5", "Cadd9/G", "Bb6", "E7#9", "Am/G")

    /** [chords] simplified at [level], in the same order */
    private fun atLevel(level: Int): List<String> = chords.map { ChordSimplifier.simplify(it, ChordProfile.forLevel(level)) }

    @Test
    fun levelZeroKeepsOnlyMajorChords() {
        assertEquals(
            listOf("D", "A", "B", "C", "D", "D", "C", "C", "E", "G", "G", "F#", "C", "C", "Bb", "E", "A"),
            atLevel(0),
        )
    }

    @Test
    fun levelOneKeepsMinorsToo() {
        assertEquals(
            listOf("D", "Am", "Bm", "C", "D", "D", "C", "C", "Em", "G", "G", "F#m", "C", "C", "Bb", "E", "Am"),
            atLevel(1),
        )
    }

    @Test
    fun levelTwoKeepsSeventhsAndSus() {
        assertEquals(
            listOf("D7", "Am7", "Bm", "C", "Dsus4", "D", "C", "C", "Em7", "G7", "G7", "F#m7", "C", "C", "Bb", "E7", "Am"),
            atLevel(2),
        )
    }

    @Test
    fun levelThreeKeepsBassNotes() {
        assertEquals(
            listOf("D7/G", "Am7", "Bm", "C", "Dsus4/F#", "D", "C", "C", "Em7", "G7", "G7", "F#m7/C#", "C", "C/G", "Bb", "E7", "Am/G"),
            atLevel(3),
        )
    }

    @Test
    fun levelFourKeepsEveryChordAsWritten() {
        assertEquals(chords, atLevel(ChordProfile.ORIGINAL_LEVEL))
        assertNull(ChordProfile.effective(ChordProfile.ORIGINAL_LEVEL, null))
    }

    @Test
    fun seventhSusChordsAreKeptAtTheSeventhsLevelButNotTurnedIntoSevenths() {
        assertEquals("F#7sus4", ChordSimplifier.simplify("F#7sus4", ChordProfile.forLevel(2)))
        assertEquals("F#7sus", ChordSimplifier.simplify("F#7sus", ChordProfile.forLevel(2)))
        assertEquals("F#", ChordSimplifier.simplify("F#7sus4", ChordProfile.forLevel(1)))
        // with 7 chords kept but not sus, it's the sus chord that stays (here dropped), not a plain seventh
        val noSus = ChordProfile(kept = setOf(ChordQuality.MAJOR, ChordQuality.DOM7), keepBass = false)
        assertEquals("F#", ChordSimplifier.simplify("F#7sus4", noSus))
    }

    @Test
    fun chordsAlreadySimpleEnoughKeepTheirSpelling() {
        val profile = ChordProfile.forLevel(2)
        assertEquals("Amin", ChordSimplifier.simplify("Amin", profile))
        assertEquals("Dsus", ChordSimplifier.simplify("Dsus", profile))
        assertEquals("Ebm7", ChordSimplifier.simplify("Ebm7", profile))
    }

    @Test
    fun textThatIsNotAChordIsLeftAlone() {
        val profile = ChordProfile.forLevel(0)
        for (text in listOf("N.C.", "Chorus", "Bridge", "x2", "Easy", "")) {
            assertEquals(text, ChordSimplifier.simplify(text, profile))
        }
    }

    @Test
    fun numbersTooLongForAChordAreNotAChord() {
        val profile = ChordProfile.forLevel(0)
        for (text in listOf("C99999999999", "Csus99999999999", "Am7add12345678901")) {
            assertEquals(text, ChordSimplifier.simplify(text, profile))
            assertEquals(null, ChordSimplifier.parse(text))
        }
    }

    @Test
    fun spellingsOfTheSameKindAreRecognized() {
        val kinds = mapOf(
            "C-" to ChordQuality.MINOR,
            "Cmi" to ChordQuality.MINOR,
            "CM7" to ChordQuality.MAJ7,
            "CΔ" to ChordQuality.MAJ7,
            "Cmaj" to ChordQuality.MAJOR,
            "C°7" to ChordQuality.DIM7,
            "Cø" to ChordQuality.HALF_DIM,
            "Cm7-5" to ChordQuality.HALF_DIM,
            "C+" to ChordQuality.AUG,
            "Cm(maj7)" to ChordQuality.MIN_MAJ7,
            "CmM7" to ChordQuality.MIN_MAJ7,
            "C7sus4" to ChordQuality.SEVEN_SUS4,
            "C(add9)" to ChordQuality.ADD9,
            "C6/9" to ChordQuality.SIX,
            "Cm6" to ChordQuality.MINOR_SIX,
            "Cmajor" to ChordQuality.MAJOR,
            "Cmajor7" to ChordQuality.MAJ7,
            "Cma7" to ChordQuality.MAJ7,
            "CMA7" to ChordQuality.MAJ7,
            "Cminor" to ChordQuality.MINOR,
            "Cminor7" to ChordQuality.MIN7,
            "CmMAJ7" to ChordQuality.MIN_MAJ7,
            "Cº7" to ChordQuality.DIM7,
            "CAug" to ChordQuality.AUG,
            "C7+" to ChordQuality.DOM7,
            "CAdd9" to ChordQuality.ADD9,
            "CMadd9" to ChordQuality.ADD9,
            "Cadd#11" to ChordQuality.MAJOR,
            "C69" to ChordQuality.SIX,
            "Cadd9/#11" to ChordQuality.ADD9,
            "Cm7/b5" to ChordQuality.HALF_DIM,
        )
        for ((name, kind) in kinds) {
            assertEquals(kind, ChordSimplifier.parse(name)?.quality, name)
        }
    }

    @Test
    fun spelledOutChordsAreSimplified() {
        assertEquals("C", ChordSimplifier.simplify("Cmajor7", ChordProfile.forLevel(1)))
        assertEquals("A", ChordSimplifier.simplify("Aminor", ChordProfile.forLevel(0)))
        assertEquals("Aminor", ChordSimplifier.simplify("Aminor/G", ChordProfile.forLevel(1)))
        // the kind doesn't say what's added, so a simplified chord loses it
        assertEquals("C", ChordSimplifier.simplify("Cadd#11", ChordProfile.forLevel(2)))
        assertEquals("C7", ChordSimplifier.simplify("C7+", ChordProfile.forLevel(2)))
    }

    @Test
    fun everyNamePianoChordReadsIsAChordHereToo() {
        val parts = listOf(
            "", "major", "Major", "maj", "Maj", "MAJ", "Ma", "M", "ma7", "MA7", "Δ", "^", "minor", "min", "mi", "m", "-", "dim", "°", "º", "o",
            "ø", "aug", "Aug", "+", "2", "4", "5", "6", "69", "6/9", "7", "9", "11", "13", "sus", "sus2", "sus4", "add9", "Add9", "add#11",
            "addb6", "/9", "/#11", "/b5", "no3", "no5", "b5", "-5", "#5", "+5", "#9", "(maj7)", "(b9)",
        )
        val endings = listOf("", "7", "sus4", "add9", "addb6", "aug", "+", "/9", "/#11", "no3", "b5", "(maj7)")
        val names = parts.flatMap { a -> parts.flatMap { b -> endings.map { c -> "C$a$b$c" } } }.distinct()
        val read = names.filter { PianoChord.notes(it) != null }
        assertTrue(read.size > 1_000)
        assertEquals(emptyList(), read.filter { ChordSimplifier.parse(it) == null })
        assertEquals(emptyList(), read.filter { ChordSimplifier.parse("$it/G")?.bass != "G" })
    }

    @Test
    fun solfegeAndMisspelledChordsAreNotChords() {
        // plain text is searched for chords with this, where LA and MI are words; PianoChord reads these
        for (name in listOf("DO", "RE", "MI", "SOL", "LA", "SI", "SOLm/RE", "E/SOL#")) {
            assertNotNull(PianoChord.notes(name), name)
            assertNull(ChordSimplifier.parse(name), name)
        }
        // these are fixed in the tab instead
        for (name in listOf("C/G*", "am7", "Gm#")) {
            assertNull(PianoChord.notes(name), name)
            assertNull(ChordSimplifier.parse(name), name)
        }
    }

    @Test
    fun aCustomProfileCanTurnMinorsIntoMajors() {
        val profile = ChordCustomization().withQuality(ChordQuality.MINOR, keep = false).applyTo(ChordProfile.forLevel(1))
        assertEquals("A", ChordSimplifier.simplify("Am", profile))
        assertEquals("B", ChordSimplifier.simplify("Bdim", profile))
    }

    @Test
    fun aCustomProfileCanKeepTheChordsOneInstrumentPlays() {
        // an instrument with major, minor, dim, aug, 7, maj7 and m7 chords for each root (issue #150)
        val customization = listOf(ChordQuality.DIM, ChordQuality.AUG, ChordQuality.DOM7, ChordQuality.MAJ7, ChordQuality.MIN7)
            .fold(ChordCustomization()) { c, quality -> c.withQuality(quality, keep = true) }
        val profile = customization.applyTo(ChordProfile.forLevel(1))
        assertEquals(
            listOf("C", "Em7", "Bdim", "Caug", "Cmaj7", "G7", "D", "Am"),
            listOf("Cadd9", "Em7b5", "Bdim7", "Caug", "Cmaj9", "G13", "Dsus4/F#", "Am/G").map { ChordSimplifier.simplify(it, profile) },
        )
    }

    @Test
    fun customChangesStayWhenTheSliderMoves() {
        val customization = ChordCustomization().withQuality(ChordQuality.MAJ7, keep = true)
        assertEquals("Cmaj7", ChordSimplifier.simplify("Cmaj9", customization.applyTo(ChordProfile.forLevel(0))))
        assertEquals("Am", ChordSimplifier.simplify("Am7", customization.applyTo(ChordProfile.forLevel(1))))
        assertEquals("Am7", ChordSimplifier.simplify("Am7", customization.applyTo(ChordProfile.forLevel(2))))
    }

    @Test
    fun majorChordsCantBeRemoved() {
        val profile = ChordCustomization().withQuality(ChordQuality.MAJOR, keep = false).applyTo(ChordProfile.forLevel(0))
        assertEquals("C", ChordSimplifier.simplify("C7", profile))
    }

    @Test
    fun customizingTheTopLevelOnlyChangesWhatWasChanged() {
        assertNull(ChordProfile.effective(ChordProfile.ORIGINAL_LEVEL, ChordCustomization()))
        val profile = ChordProfile.effective(ChordProfile.ORIGINAL_LEVEL, ChordCustomization(keepBass = false))!!
        assertEquals("G9", ChordSimplifier.simplify("G9/B", profile))
    }

    @Test
    fun addingMinorsToMajorsOnlyIsMajorsAndMinors() {
        val (level, changes) = ChordCustomization(added = setOf(ChordQuality.MINOR)).normalize(0)
        assertEquals(1, level)
        assertEquals(ChordCustomization(), changes)
    }

    @Test
    fun removingMinorsMovesDownWithTheRestAdded() {
        val (level, changes) = ChordCustomization(removed = setOf(ChordQuality.MINOR)).normalize(2)
        assertEquals(0, level)
        assertEquals(ChordCustomization(added = setOf(ChordQuality.DOM7, ChordQuality.MIN7, ChordQuality.SUS4, ChordQuality.SEVEN_SUS4)), changes)
        assertEquals(ChordProfile.forLevel(2).kept - ChordQuality.MINOR, changes.applyTo(ChordProfile.forLevel(level)).kept)
    }

    @Test
    fun keepingBassNotesAtSeventhsIsAllButRareChords() {
        assertEquals(3 to ChordCustomization(), ChordCustomization(keepBass = true).normalize(2))
    }

    @Test
    fun removingAChordFromEveryChordKeepsExtensions() {
        val (level, changes) = ChordCustomization(removed = setOf(ChordQuality.MAJ7)).normalize(ChordProfile.ORIGINAL_LEVEL)
        assertEquals(3, level)
        val profile = changes.applyTo(ChordProfile.forLevel(level))
        assertEquals(ChordQuality.entries.toSet() - ChordQuality.MAJ7, profile.kept)
        assertEquals(true, profile.keepExtras)
        assertEquals("G9", ChordSimplifier.simplify("G9", profile))

        // repeated chords are still kept, as they were at every chord
        assertEquals(false, profile.removeRepeats)
        assertEquals(ChordProfile.ORIGINAL_LEVEL to ChordCustomization(), changes.withQuality(ChordQuality.MAJ7, keep = true).normalize(level))
    }

    @Test
    fun everyChordKeepsRepeatsUnlessTheUserRemovesThem() {
        val every = ChordProfile.forLevel(ChordProfile.ORIGINAL_LEVEL)
        assertEquals(false, ChordCustomization().applyTo(every).removeRepeats)
        assertEquals(true, ChordCustomization().applyTo(ChordProfile.forLevel(3)).removeRepeats)

        val (level, changes) = ChordCustomization(keepRepeats = false).normalize(ChordProfile.ORIGINAL_LEVEL)
        assertEquals(ChordProfile.ORIGINAL_LEVEL, level)
        assertEquals(true, changes.applyTo(every).removeRepeats)
        assertEquals(true, changes.changes(level))
    }

    @Test
    fun changesThatMatchTheLevelArentCustom() {
        assertEquals(false, ChordCustomization().changes(1))
        assertEquals(true, ChordCustomization(added = setOf(ChordQuality.DOM7)).changes(1))
        assertEquals(true, ChordCustomization(keepRepeats = true).changes(1))
        assertEquals(false, ChordCustomization(keepRepeats = true).changes(ChordProfile.ORIGINAL_LEVEL))
    }
}
