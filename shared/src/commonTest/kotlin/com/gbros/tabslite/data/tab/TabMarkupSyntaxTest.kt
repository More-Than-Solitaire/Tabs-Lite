package com.gbros.tabslite.data.tab

import com.gbros.tabslite.data.tab.editor.ChordLine
import com.gbros.tabslite.data.tab.editor.PlacedChord
import com.gbros.tabslite.data.tab.editor.RawLine
import com.gbros.tabslite.data.tab.editor.TabMarkup
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

/** Tests of [TabMarkupSyntax] */
class TabMarkupSyntaxTest {
    /** The text, in-tab flag and blank-line-before flag of each segment [TabMarkupSyntax] finds in [content] */
    private fun segments(content: String) = TabMarkupSyntax.segments(content).map { Triple(it.text, it.inTab, it.blankLineBefore) }

    @Test
    fun contentIsSplitAtItsTabBlocks() {
        assertEquals(
            listOf(Triple("Intro", false, false), Triple("{ch:C}one", true, false), Triple("between", false, false), Triple("two\nthree", true, false)),
            segments("Intro\n[tab]{ch:C}one[/tab]\nbetween\n[tab]two\nthree[/tab]\n"),
        )
    }

    @Test
    fun emptySegmentsAreLeftOut() {
        assertEquals(emptyList(), segments(""))
        assertEquals(emptyList(), segments(" \n[tab] [/tab]\n"))
        assertEquals(listOf(Triple("a", true, false)), segments("[tab]a[/tab]"))
    }

    @Test
    fun aBlankLineBetweenSegmentsIsRemembered() {
        assertEquals(listOf(Triple("a", true, false), Triple("b", true, true)), segments("[tab]a[/tab]\n\n[tab]b[/tab]"))
        assertEquals(listOf(Triple("a", true, false), Triple("b", true, false)), segments("[tab]a[/tab]\n[tab]b[/tab]"))
        assertEquals(listOf(Triple("a", true, false), Triple("b", true, true)), segments("[tab]a[/tab]\r\n \r\n[tab]b[/tab]"))
        assertEquals(listOf(Triple("a", true, false), Triple("b", true, true)), segments("[tab]a[/tab]\n[tab]\n\n[/tab]\n[tab]b[/tab]"))
        assertEquals(listOf(Triple("text", false, false), Triple("b", true, true)), segments("text\n\n[tab]b[/tab]"))
        assertEquals(listOf(Triple("a", true, false), Triple("text", false, true)), segments("[tab]a[/tab]\n\ntext"))
    }

    @Test
    fun thereIsNoGapBeforeTheFirstSegment() {
        assertEquals(listOf(Triple("a", true, false)), segments("\n\n[tab]a[/tab]"))
    }

    @Test
    fun blankLinesAtTheEdgesOfATabBlockAreOnlyAGapForTheEditor() {
        val content = "[tab]a\n\n[/tab][tab]\n\nb[/tab]"
        assertEquals(listOf(Triple("a", true, false), Triple("b", true, false)), segments(content))
        assertEquals(
            listOf(Triple("a", true, false), Triple("b", true, true)),
            TabMarkupSyntax.segments(content, blankLinesInsideTabBlocksCount = true).map { Triple(it.text, it.inTab, it.blankLineBefore) },
        )
    }

    @Test
    fun theEditorSplitsContentWhereTheTabScreenDoes() {
        val content = "Intro {ch:C}\n\n[tab]{ch:Am}one[/tab]\n[tab]two[/tab]\n\ntext\n\n[tab]e|--0--|\nB|--1--|[/tab]"
        val shown = TabContent(content).contentBlocks.map { it.tab to it.spaceBefore }
        val edited = TabMarkup.parse(content).blocks.map { it.inTab to (it.lines.first() == ChordLine("")) }
        assertEquals(shown, edited)
    }

    @Test
    fun aSectionHeaderIsALineOfOneBracketedName() {
        assertEquals("Chorus", TabMarkupSyntax.sectionName("[Chorus]"))
        assertEquals("Verse 2", TabMarkupSyntax.sectionName("  [Verse 2] "))
        assertNull(TabMarkupSyntax.sectionName("[a] and [b]"))
        assertNull(TabMarkupSyntax.sectionName("Chorus"))
        assertNull(TabMarkupSyntax.sectionName("[]"))
    }

    @Test
    fun aLineIsReadWithItsChordsWhereTheirTagsWere() {
        assertEquals(ChordLine("Hello world", listOf(PlacedChord(0, "C"), PlacedChord(6, "G/B"))), TabMarkup.parseLine("{ch:C}Hello {ch:G/B}world"))
        assertEquals(ChordLine("no chords"), TabMarkup.parseLine("no chords"))
    }

    @Test
    fun aLineWithAChordTagThatIsNeverClosedIsKeptAsItIs() {
        assertEquals(RawLine("{ch:C}Hello {ch:G"), TabMarkup.parseLine("{ch:C}Hello {ch:G"))
        assertEquals(RawLine("{ch:"), TabMarkup.parseLine("{ch:"))
    }

    @Test
    fun aLineIsWrittenBackWithItsChordTags() {
        val line = "{ch:C}Hello {ch:G/B}world"
        assertEquals(line, TabMarkup.serializeLine(TabMarkup.parseLine(line)))
        assertEquals("[C]Hello [G/B]world", TabMarkup.serializeLine(TabMarkup.parseLine(line)) { "[$it]" })
    }

    @Test
    fun theFirstLineOfSeveralInATabBlockKeepsItsIndent() {
        assertEquals(listOf(Triple("   PM---|\ne|--0---|", true, false)), segments("[tab]   PM---|\ne|--0---|[/tab]"))
        assertEquals(listOf(Triple("   PM---|\ne|--0---|", true, false)), segments("[tab]\n  \n   PM---|\ne|--0---|  \n[/tab]"))
        // a line on its own has nothing to line up with
        assertEquals(listOf(Triple("one", true, false)), segments("[tab]\n   one \n[/tab]"))
    }

    @Test
    fun aChordAboveTheMiddleOfALineStaysThereWhenTheTabIsSaved() {
        val content = "[tab]    {ch:G}\nwords here[/tab]"
        assertEquals(content, TabMarkup.serialize(TabMarkup.parse(content)))
    }
}
