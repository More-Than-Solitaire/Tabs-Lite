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
    fun bassNotesAreKept() = assertLookups(
        "D/F#" to "D/F#",
        "E7sus/B" to "E7sus4/B",
        "C/C" to "C",
        "C6/9" to "C6/9",
        "Amaj7sus2/E" to "Amaj7sus2/E",
    )

    @Test
    fun namesWithNoKindAreLookedUpAsWritten() = assertLookups(
        "N.C." to "N.C.",
        "C7#9b13" to "C7#9b13",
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
