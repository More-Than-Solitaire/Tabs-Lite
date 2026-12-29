package com.gbros.tabslite.data.filter

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class SearchCompletionTest {
    /** [text] finished with "X" in each way it can be, with the search that finds the names */
    private fun completed(text: String): Map<String, String?>? = SearchCompletion.of(text)?.associate { it.complete("X") to it.songsQuery }

    @Test
    fun onlyWordsAreNotCompleted() {
        assertNull(SearchCompletion.of("oasis wonder"))
        assertNull(SearchCompletion.of("re: stacks"))
        assertNull(SearchCompletion.of("\"let it b\""))
        assertNull(SearchCompletion.of(""))
    }

    @Test
    fun aKeywordIsFinishedWithItsNamesAndTheRestStays() {
        assertEquals(mapOf("artist:\"X\"" to null), completed("artist:"))
        assertEquals(mapOf("artist:\"X\"" to null), completed("by: oa"))
        assertEquals(mapOf("title:\"X\"" to null), completed("song:won"))
        assertEquals(mapOf("wonderwall artist:\"X\"" to "wonderwall artist:oa"), completed("wonderwall artist:oa"))
        assertEquals(mapOf("wonderwall artist:\"X\"" to "wonderwall"), completed("wonderwall artist:"))
        assertEquals(mapOf("artist:\"Oasis\" title:\"X\"" to "artist:\"Oasis\" title:won"), completed("artist:\"Oasis\" title:won"))
        assertEquals(mapOf("wonderwall -artist:\"X\"" to "wonderwall artist:oa"), completed("wonderwall -artist:oa"))
        // nothing to find songs with, only some to leave out
        assertEquals(mapOf("-live artist:\"X\"" to null), completed("-live artist:oa"))
    }

    @Test
    fun wordsAfterAKeywordMayBeTheRestOfTheNameOrAnother() {
        assertEquals(mapOf("artist:\"X\"" to null, "artist:pink title:\"X\"" to "artist:pink fl"), completed("artist:pink fl"))
        assertEquals(mapOf("title:\"X\"" to null, "title:let artist:\"X\"" to "title:let it"), completed("title:let it"))
    }

    @Test
    fun aFinishedSearchTakesTheNameThatsMissing() {
        assertEquals(mapOf("artist:\"Oasis\" title:\"X\"" to "artist:\"Oasis\"", "artist:\"X\"" to null), completed("artist:\"Oasis\""))
        assertEquals(mapOf("artist:\"Oasis\" title:\"X\"" to "artist:\"Oasis\" won"), completed("artist:\"Oasis\" won"))
        assertEquals(mapOf("title:\"Help\" artist:\"X\"" to "title:\"Help\" beat"), completed("title:\"Help\" beat"))
        assertEquals(emptyMap(), completed("artist:\"Oasis\" title:\"Wonderwall\" live"))
    }

    @Test
    fun namesFitWhatIsTypedOfThem() {
        val names = listOf("Pink Floyd", "PINK FLOYD", "P!nk", "Pinkfong", "Floyd Cramer", "")
        assertEquals(listOf("Pink Floyd"), SearchCompletion.of("artist:pink fl")!!.first().fitting(names))
        assertEquals(listOf("Pink Floyd", "Pinkfong"), SearchCompletion.of("artist:\"pink")!!.first().fitting(names))
        assertEquals(listOf("Pink Floyd", "P!nk", "Pinkfong", "Floyd Cramer"), SearchCompletion.of("artist:")!!.first().fitting(names))
        // still typing between the quotes, and done
        assertEquals(listOf("Pink Floyd", "Pinkfong"), SearchCompletion.of("artist:\"pin\"")!!.last().fitting(names))
        assertEquals(emptyList(), SearchCompletion.of("artist:\"Pink Floyd\"")!!.last().fitting(names))
    }

    @Test
    fun quotesInANameDontEndThePhrase() {
        assertEquals("artist:\"Weird Al Yankovic\"", SearchScope.Artist.textFor("\"Weird Al\" Yankovic"))
    }
}
