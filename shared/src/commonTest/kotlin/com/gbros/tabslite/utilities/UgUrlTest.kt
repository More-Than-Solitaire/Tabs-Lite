package com.gbros.tabslite.utilities

import com.gbros.tabslite.data.tab.TabType
import kotlin.test.assertEquals
import kotlin.test.Test

/** Tests of [ugSearchUrl] and [ugSuggestionUrl] */
class UgUrlTest {
    /** The start of the expected search URLs */
    private val base = "https://api.ultimate-guitar.com/api/v1/tab/search"

    @Test
    fun aPlainSearchKeepsItsPageAndTypes() {
        assertEquals(
            "$base?title=Wonderwall&page=2&type[]=300&type[]=200&official[]=0",
            ugSearchUrl("Wonderwall", null, 2, setOf(TabType.Tabs, TabType.Chords)),
        )
    }

    @Test
    fun specialCharactersInTheTitleAreEncoded() {
        // unencoded, '#' would cut off the page and types and '&' would start a new parameter
        assertEquals(
            "$base?title=C%23%20Blues%20%26%20more%2B&page=3&type[]=300&official[]=0",
            ugSearchUrl("C# Blues & more+", null, 3, setOf(TabType.Chords)),
        )
    }

    @Test
    fun nonAsciiTitlesAreEncodedAsUtf8() {
        assertEquals(
            "$base?title=%D7%9E%D7%90%D7%99%D7%A8&page=1&type[]=300&official[]=0",
            ugSearchUrl("מאיר", null, 1, setOf(TabType.Chords)),
        )
    }

    @Test
    fun anArtistSearchDropsTheIdPrefix() {
        assertEquals(
            "$base?title=&page=1&artist_id=1234&type[]=300&official[]=0",
            ugSearchUrl("", "7567-1234", 1, setOf(TabType.Chords)),
        )
    }

    @Test
    fun suggestionQueriesAreEncoded() {
        assertEquals(
            "https://api.ultimate-guitar.com/api/v1/tab/suggestion?q=guns%20n",
            ugSuggestionUrl("guns n"),
        )
    }
}
