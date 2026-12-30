package com.gbros.tabslite.data.filter

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/** The same cases as the backend's (`functions/test/search.test.ts`, "search syntax") and the website's, so all three read text alike */
class SearchTextTest {
    /** What [text] is read as: each clause's sign, scope and folded text, quoted for a phrase */
    private fun read(text: String): String = SearchText.parse(text).clauses.joinToString(" ") { clause ->
        val words = clause.text.ifEmpty { clause.words.joinToString(" ") }
        (if (clause.exclude) "-" else "+") + (clause.scope?.let { "${it.key}:" } ?: "") + if (clause.phrase) "\"$words\"" else words
    }

    private fun matches(text: String, song: String, artist: String = "", lyrics: String = ""): Boolean =
        SearchText.parse(text).matches(song, artist) { lyrics }

    @Test
    fun wordsAndPhrasesAreScoped() {
        assertEquals("+artist:oasis +wonderwall", read("artist:oasis wonderwall"))
        assertEquals("+artist:\"meir ariel\"", read("by:\"meir ariel\""))
        assertEquals("+title:wonder", read("Title: wonder"))
        assertEquals("+title:wonder", read("song:wonder"))
        assertEquals("+lyrics:\"backbeat the word\"", read("lyrics:\"backbeat the word\""))
    }

    @Test
    fun quotesMakePhrasesAndAMinusLeavesOut() {
        assertEquals("+\"let it be\"", read("\"let it be\""))
        assertEquals("+hallelujah -live", read("hallelujah -live"))
        assertEquals("-artist:cohen +hallelujah", read("-artist:cohen hallelujah"))
        assertEquals("-live", read("-live"))
    }

    @Test
    fun anythingElseIsText() {
        assertEquals("+re +stacks", read("re: stacks"))
        assertEquals("+let +it +be", read("\"let it be"))
        assertEquals("", read("artist:"))
        assertEquals("+a +b", read("a - b"))
        assertEquals("", read("  "))
    }

    @Test
    fun partsSayWhereEachKeywordAndItsWordsAre() {
        val text = "wonder  artist: \"pink floyd\" -title:live lyrics:"
        val parts = SearchText.parts(text)
        assertEquals(listOf("wonder", "artist: \"pink floyd\"", "-title:live", "lyrics:"), parts.map { text.substring(it.start, it.end) })
        assertEquals(listOf("wonder", "\"pink floyd\"", "live", ""), parts.map { text.substring(it.valueStart, it.end) })
    }

    @Test
    fun namesKeepTheirPunctuationWithoutBracketsOrCommas() {
        assertEquals(listOf("p!nk", "live", "ac/dc", "beyonces"), SearchText.punctuatedWords("P!nk (Live), AC/DC Beyonc\u00e9's"))
        assertTrue(SearchText.parse("off!").requiresPunctuation)
        assertFalse(SearchText.parse("off").requiresPunctuation)
    }

    @Test
    fun onlyTextAfterLyricsSearchesThem() {
        assertTrue(SearchText.parse("oasis -lyrics:maybe").searchesLyrics)
        assertFalse(SearchText.parse("title:wonderwall oasis lyrics:").searchesLyrics)
    }

    @Test
    fun marksMostPeopleLeaveOutAreIgnored() {
        assertEquals("cafe", SearchText.fold("Cafe\u0301"))
        assertEquals("cafe", SearchText.fold("CAF\u00c9"))
        assertEquals("\u05e9\u05dc\u05d5\u05dd", SearchText.fold("\u05e9\u05b8\u05dc\u05d5\u05b9\u05dd"))
        assertEquals("\u03b1\u03b3\u03b1\u03c0\u03b7", SearchText.fold("\u03b1\u03b3\u03ac\u03c0\u03b7"))
        assertEquals("\u0435\u043b\u043a\u0430", SearchText.fold("\u0401\u043b\u043a\u0430"))
        // composed again, as Korean syllables fall apart into letters
        assertEquals("\ud55c\uad6d", SearchText.fold("\ud55c\uad6d"))
    }

    @Test
    fun halfTypedWordsMatchFromTheStartOfAWord() {
        assertTrue(matches("wond", "Wonderwall", "Oasis"))
        assertTrue(matches("oas wond", "Wonderwall", "Oasis"))
        assertFalse(matches("wall", "Wonderwall", "Oasis"))
        assertTrue(matches("beyonce", "Halo", "Beyonc\u00e9"))
    }

    @Test
    fun aScopeOnlyMatchesThere() {
        assertTrue(matches("artist:queen", "Radio Ga Ga", "Queen"))
        assertFalse(matches("artist:queen", "Dancing Queen", "ABBA"))
        assertTrue(matches("lyrics:saviour", "Wonderwall", "Oasis", "you're gonna be the one that saves me, my saviour"))
        assertFalse(matches("saviour", "Wonderwall", "Oasis", "my saviour"))
    }

    @Test
    fun aPhraseIsWholeWordsInOrder() {
        assertTrue(matches("\"let it be\"", "Let It Be (Live)"))
        assertFalse(matches("\"let it be\"", "Let Me Be"))
        assertFalse(matches("\"let it b\"", "Let It Be"))
    }

    @Test
    fun aWordToLeaveOutIsWhole() {
        assertFalse(matches("-live", "Let It Be (Live)"))
        assertTrue(matches("-liv", "Let It Be (Live)"))
        assertTrue(matches("-artist:cohen hallelujah", "Hallelujah", "Jeff Buckley"))
        assertFalse(matches("-artist:cohen hallelujah", "Hallelujah", "Leonard Cohen"))
    }

    @Test
    fun typedPunctuationMustBeInTheName() {
        assertTrue(matches("p!n", "So What", "P!nk"))
        assertTrue(matches("pink", "So What", "Pink"))
        assertFalse(matches("off!", "Off", "Off"))
        assertTrue(SearchText.parse("off!").matches("Off", "Off", ignorePunctuation = true) { "" })
        assertTrue(matches("ac/dc", "Thunderstruck", "AC/DC"))
    }

    @Test
    fun plainTextLeavesOutTheSyntax() {
        assertEquals("oasis wonder", SearchText.withoutSyntax("artist:oasis wonder -live"))
        assertEquals("P!nk So", SearchText.withoutSyntax("P!nk So"))
    }
}
