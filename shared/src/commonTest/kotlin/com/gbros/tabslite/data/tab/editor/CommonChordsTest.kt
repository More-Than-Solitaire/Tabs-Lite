package com.gbros.tabslite.data.tab.editor

import kotlin.test.Test
import kotlin.test.assertEquals

/** Tests of [CommonChords] */
class CommonChordsTest {
    @Test
    fun allIsEveryRootInEachKindInOrder() {
        assertEquals(CommonChords.ROOTS.size * CommonChords.KINDS.size, CommonChords.ALL.size)
        assertEquals("C", CommonChords.ALL.first())
        assertEquals("Ab" + "aug", CommonChords.ALL.last())
        assertEquals(CommonChords.ALL.size, CommonChords.ALL.toSet().size)
    }

    @Test
    fun suggestionsStartWithTheTabsOwnChords() {
        val suggestions = CommonChords.suggestions("", listOf("F#m7b5", "G"))
        assertEquals(listOf("F#m7b5", "G", "C", "D"), suggestions.take(4))
        assertEquals(18, suggestions.size)
        assertEquals(suggestions.size, suggestions.toSet().size)
    }

    @Test
    fun suggestionsStartWithWhatWasTyped() {
        assertEquals(listOf("Bbsus4/F", "Bb", "Bbm", "Bb7"), CommonChords.suggestions(" bb", listOf("Am", "Bbsus4/F")).take(4))
        assertEquals(emptyList(), CommonChords.suggestions("H", listOf("Am")))
    }
}
