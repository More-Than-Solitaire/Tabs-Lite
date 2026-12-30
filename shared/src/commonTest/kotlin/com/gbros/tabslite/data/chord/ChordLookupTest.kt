package com.gbros.tabslite.data.chord

import kotlin.test.Test
import kotlin.test.assertEquals

/** Ported to the web as `chordLookup.test.ts`; keep the cases the same */
class ChordLookupTest {
    /** Asserts that each chord in [expected] is looked up by the name paired with it */
    private fun assertLookups(vararg expected: Pair<String, String>) {
        assertEquals(expected.toMap(), expected.associate { (chord, _) -> chord to ChordLookup.lookupName(chord) })
    }

    @Test
    fun everyKindIsItsOwnLookupName() {
        // two kinds with the same notes would be looked up as one of them, and Ab5 is an Ab power chord
        for (root in listOf("C", "F#", "Ab")) {
            for (kind in ChordLookup.KINDS) assertEquals(root + kind, ChordLookup.lookupName(root + kind))
        }
    }

    @Test
    fun otherSpellingsAreLookedUpTheServersWay() = assertLookups(
        "E7sus" to "E7sus4",
        "Csus" to "Csus4",
        "CM7" to "Cmaj7",
        "CΔ" to "Cmaj7",
        "Cmaj" to "C",
        "C-7" to "Cm7",
        "Bbmin7" to "Bbm7",
        "D2" to "Dadd9",
        "C°7" to "Cdim7",
        "Cø" to "Cm7b5",
        "C+" to "Caug",
        "C7#5" to "Caug7",
        "C+7" to "Caug7",
        "Cm(maj7)" to "Cm(maj7)",
        "CmM7" to "Cm(maj7)",
        "C69" to "C6/9",
        "D#b5" to "D#(b5)",
        "Amaj7sus2" to "Amaj7sus2",
        "F♯m" to "F#m",
    )

    @Test
    fun chordsReportedAsMissingAreFound() = assertLookups(
        "Fadd#11" to "Fadd#11",
        "Dmadd4" to "Dmadd11",
        "Dm7add4" to "Dm7add11",
        "Dadd4add9" to "Dadd9add11",
        "A6sus" to "A6sus4",
        "Dmmaj7add9" to "Dm(maj9)",
        "GmM13" to "Gm(maj13)",
        "E7+5-9" to "E7#5b9",
        "Aaddb6" to "Aaddb6",
        "Em7/9" to "Em9",
        "D7/9" to "D9",
        "Cadd9/#11" to "Cadd9#11",
        "D#ma7" to "D#maj7",
        "Cma7" to "Cmaj7",
        "Cmadd9" to "Cmadd9",
        "A#º" to "A#dim",
        "Dm#5" to "Dm#5",
        "Emmaj9" to "Em(maj9)",
        "F7M" to "Fmaj7",
        "Cm7M" to "Cm(maj7)",
        "GMA7" to "Gmaj7",
        "BAug" to "Baug",
        "CAdd9" to "Cadd9",
        "FAdd9" to "Fadd9",
        "G7add13" to "G13",
        "Fmaj7add13" to "Fmaj13",
        "Dm7#5" to "Dm7#5",
        "G6add11" to "G6add11",
        "Cmajor" to "C",
        "Cmajor7" to "Cmaj7",
        "Aminor" to "Am",
        "C/G*" to "C/G",
        "Am7**" to "Am7",
    )

    @Test
    fun solfegeInCapitalsIsRead() = assertLookups(
        "DO" to "C",
        "SOLm" to "Gm",
        "MI7" to "E7",
        "FA#m7" to "F#m7",
        "SIb" to "Bb",
        "RE/MI" to "D/E",
        "E/SOL#" to "E/G#",
        "MIm/LA" to "Em/A",
        "Do" to "Ddim",
    )

    @Test
    fun onlyNoChordIsNoChord() {
        for (chord in listOf("NC", "N.C.", "n.c.", " NC ")) assertEquals(true, ChordLookup.isNoChord(chord), chord)
        for (chord in listOf("F  Cm", "Cfoo", "C")) assertEquals(false, ChordLookup.isNoChord(chord), chord)
    }

    @Test
    fun bassNotesAreKept() = assertLookups(
        "D/F#" to "D/F#",
        "E7sus/B" to "E7sus4/B",
        "C/C" to "C",
        "C6/9" to "C6/9",
        "Amaj7sus2/E" to "Amaj7sus2/E",
        "F#mmaj7/E#" to "F#m(maj7)/E#",
        "D6add9/A" to "D6/9/A",
        "Em7/9/D" to "Em9/D",
    )

    @Test
    fun namesWithNoKindAreLookedUpAsWritten() = assertLookups(
        "N.C." to "N.C.",
        "C13#9" to "C13#9",
        "Fm#" to "Fm#",
        "Cfoo" to "Cfoo",
    )

    @Test
    fun simplerChordsOnlyHaveTheChordsOwnNotesFirst() {
        fun simplest(chord: String) = ChordLookup.simplerNames(chord).first()
        assertEquals("Asus2", simplest("Amaj7sus2"))
        assertEquals("Amaj7sus2", simplest("Amaj7sus2/E"))
        assertEquals("C7", simplest("C7#9"))
        assertEquals("C7#9", simplest("C7#9b13"))
        assertEquals("Cm", simplest("Cm(maj7)"))
        assertEquals("D", simplest("D/F#"))
        assertEquals("C7sus4", simplest("C9sus4"))
    }

    @Test
    fun simplifyingIsTheLastResort() {
        // no chord fits inside C(b5), so it's what the simplify slider makes it
        assertEquals(listOf("C"), ChordLookup.simplerNames("C(b5)"))
        assertEquals(emptyList(), ChordLookup.simplerNames("N.C."))
        assertEquals(listOf("C5"), ChordLookup.simplerNames("C"))
    }
}
