package com.gbros.tabslite.data.tab.editor

import kotlin.test.Test
import kotlin.test.assertEquals

/**
 * What the editor writes for a tab that was opened and saved without being changed
 */
class TabMarkupRoundTripTest {
    /** [content] as [TabMarkup] writes it after parsing it */
    private fun saved(content: String) = TabMarkup.serialize(TabMarkup.parse(content))

    @Test
    fun aBlankLineAtTheEndOfATabBlockIsWrittenAfterIt() {
        assertEquals("[tab]foo[/tab]\n\nbar", saved("[tab]foo\n\n[/tab]bar"))
        assertEquals("[tab]foo[/tab]\n\n[tab]bar[/tab]", saved("[tab]foo\n\n[/tab][tab]bar[/tab]"))
    }

    @Test
    fun aBlankLineAtTheStartOfATabBlockIsWrittenBeforeIt() {
        assertEquals("[tab]foo[/tab]", saved("[tab]\n\nfoo[/tab]"))
        assertEquals("intro\n\n[tab]foo[/tab]", saved("intro[tab]\n\nfoo[/tab]"))
        assertEquals("[tab]one[/tab]\n\n[tab]foo[/tab]", saved("[tab]one[/tab][tab]\n\nfoo[/tab]"))
    }

    @Test
    fun blankLinesBetweenBlocksAreKept() {
        val content = "Intro {ch:C}\n\n[tab]{ch:Am}one[/tab]\n[tab]two[/tab]\n\ntext"
        assertEquals(content, saved(content))
    }

    @Test
    fun anEmptyChordTagIsKept() {
        assertEquals("[tab]{ch:}foo {ch:C}bar[/tab]", saved("[tab]{ch:}foo {ch:C}bar[/tab]"))
        assertEquals("a {ch:} b", saved("a {ch:} b"))
        assertEquals(ChordLine("foo", listOf(PlacedChord(0, ""))), TabMarkup.parseLine("{ch:}foo"))
    }

    @Test
    fun aChordTagThatIsNeverClosedIsKept() {
        assertEquals("[tab]{ch:C}foo {ch:G[/tab]", saved("[tab]{ch:C}foo {ch:G[/tab]"))
    }
}
