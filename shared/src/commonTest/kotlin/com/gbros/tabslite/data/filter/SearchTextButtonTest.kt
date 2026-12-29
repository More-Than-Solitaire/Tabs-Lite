package com.gbros.tabslite.data.filter

import kotlin.test.Test
import kotlin.test.assertEquals

class SearchTextButtonTest {
    /** What a tap leaves of [text], where | is the cursor or [ and ] the ends of the selection, marked the same way */
    private fun SearchTextButton.typed(text: String): String {
        val plain = text.filterNot { it in "|[]" }
        val start = text.indexOfFirst { it in "|[" }
        val end = if (']' in text) text.indexOf(']') - 1 else start
        val typed = type(plain, start, end)
        return typed.text.substring(0, typed.cursor) + "|" + typed.text.substring(typed.cursor)
    }

    @Test
    fun aScopeIsTypedWithTheCursorAfterIt() {
        assertEquals("artist:|", SearchTextButton.Artist.typed("|"))
        assertEquals("wonderwall artist:|", SearchTextButton.Artist.typed("wonderwall|"))
        assertEquals("wonderwall title:|", SearchTextButton.Song.typed("wonderwall |"))
        assertEquals("a lyrics:| b", SearchTextButton.Lyrics.typed("a |b"))
    }

    @Test
    fun theCursorGoesBetweenTheQuotes() {
        assertEquals("\"|\"", SearchTextButton.Phrase.typed("|"))
        assertEquals("artist:\"|\"", SearchTextButton.Phrase.typed("artist:|"))
        assertEquals("oasis \"|\"", SearchTextButton.Phrase.typed("oasis|"))
    }

    @Test
    fun aMinusCanGoBeforeAScope() {
        assertEquals("hallelujah -|", SearchTextButton.LeaveOut.typed("hallelujah|"))
        assertEquals("hallelujah -artist:|", SearchTextButton.Artist.typed("hallelujah -|"))
    }

    @Test
    fun selectedWordsAreTheOnesItAppliesTo() {
        assertEquals("artist:\"meir ariel\"|", SearchTextButton.Artist.typed("[meir ariel]"))
        assertEquals("artist:oasis| wonderwall", SearchTextButton.Artist.typed("[oasis] wonderwall"))
        assertEquals("\"let it be\"|", SearchTextButton.Phrase.typed("[let it be]"))
    }
}
