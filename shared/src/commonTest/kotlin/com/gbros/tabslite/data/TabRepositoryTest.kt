package com.gbros.tabslite.data

import kotlin.test.assertEquals
import kotlin.test.Test

/** Tests of [TabRepository]'s search suggestion helpers */
class TabRepositoryTest {
    @Test
    fun suggestionsAreStoredByTheWholeQueryInLowercase() {
        assertEquals("wonderwall", TabRepository.suggestionKey("Wonderwall"))
        assertEquals("oasis wonderwall", TabRepository.suggestionKey("  Oasis \t Wonderwall "))
        assertEquals(100, TabRepository.suggestionKey("a".repeat(150)).length)
    }

    @Test
    fun theShownSuggestionsThatStillMatchStayUntilTheNewOnesArrive() {
        val shown = listOf("Wonderwall", "Wonderful Tonight", "Oasis")
        assertEquals(listOf("Wonderwall"), TabRepository.matchingSuggestions(shown, "wonderw"))
        assertEquals(listOf("Wonderwall", "Wonderful Tonight"), TabRepository.matchingSuggestions(shown, "WONDE "))
    }

    @Test
    fun nothingShownMeansNoSuggestionsMeanwhile() {
        assertEquals(emptyList<String>(), TabRepository.matchingSuggestions(emptyList(), "wonder"))
    }
}
