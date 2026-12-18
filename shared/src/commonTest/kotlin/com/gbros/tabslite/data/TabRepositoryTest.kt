package com.gbros.tabslite.data

import kotlin.test.assertEquals
import kotlin.test.Test

/** Tests of [TabRepository]'s search suggestion helpers */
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
