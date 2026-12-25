package com.gbros.tabslite.utilities

import com.gbros.tabslite.data.tab.TabContent
import kotlin.test.Test
import kotlin.test.assertEquals

class LineBreaksTest {
    @Test
    fun oddParagraphSeparatorsBecomeLineBreaksOrSpaces() {
        assertEquals("a\nb\nc\nd", "a\rb\u0085c\u2029d".withPlainLineBreaks())
        assertEquals("a b c d", "a\u001Cb\u001Dc\u001Ed".withPlainLineBreaks())
        assertEquals("a\n\r\nb\n", "a\r\r\nb\r".withPlainLineBreaks())
    }

    @Test
    fun ordinaryTextIsLeftAlone() {
        val text = "Hello\r\n\u05E9\u05DC\u05D5\u05DD\u2028\tC  G\n"
        assertEquals(text, text.withPlainLineBreaks())
    }

    @Test
    fun aTabShowsThemAsLineBreaks() {
        val shown = TabContent("[tab]{ch:C}one\rtwo\u2029\u05E9\u05DC\u05D5\u05DD[/tab]").contentBlocks.single().content.text
        assertEquals("one\ntwo\n\u05E9\u05DC\u05D5\u05DD", shown)
    }
}
