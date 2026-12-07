package com.gbros.tabslite.data

import org.junit.Assert.assertEquals
import org.junit.Test

class TabRepositoryTest {
    @Test
    fun suggestionsAreStoredByTheFirstFiveCharacters() {
        assertEquals("wonde", TabRepository.suggestionKey("wonderwall"))
        assertEquals("abc", TabRepository.suggestionKey("abc"))
    }

    @Test
    fun longerQueriesFilterTheStoredSuggestions() {
        val stored = listOf("Wonderwall", "Wonderful Tonight", "Wonder of You")
        assertEquals(listOf("Wonderwall"), TabRepository.matchingSuggestions(stored, "wonderw"))
        assertEquals(stored, TabRepository.matchingSuggestions(stored, "WONDE"))
    }

    @Test
    fun nothingStoredMeansNoSuggestions() {
        assertEquals(emptyList<String>(), TabRepository.matchingSuggestions(null, "wonder"))
    }
}
