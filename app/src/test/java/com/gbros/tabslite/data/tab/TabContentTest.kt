package com.gbros.tabslite.data.tab

import org.junit.Assert.assertEquals
import org.junit.Test

class TabContentTest {
    /**
     * The text, `[tab]` flag and monospace flag of each rendered block
     */
    private fun blocks(content: String): List<Triple<String, Boolean, Boolean>> {
        return TabContent(content).contentBlocks.map { Triple(it.content.text, it.tab, it.monospace) }
    }

    @Test
    fun multiLineTabBlockIsMonospace() {
        val content = "[Solo]\n[tab]e|--------3-0----|\nB|-1-0-1---------|[/tab]"
        assertEquals(
            listOf(
                Triple("[Solo]", false, false),
                Triple("e|--------3-0----|\nB|-1-0-1---------|", true, true),
            ),
            blocks(content)
        )
    }

    @Test
    fun windowsLineEndingsCountAsMultipleLines() {
        val content = "[tab]G     3-5-5-4-3-3\r\nB     7-9-9-8-7-7[/tab]"
        assertEquals(true, blocks(content).single().third)
    }

    @Test
    fun singleLineTabBlockKeepsChosenFont() {
        val content = "[tab]We're just {ch:Am/E}two lost souls[/tab]\n[tab]  {ch:G}year after year[/tab]"
        assertEquals(listOf(false, false), blocks(content).map { it.third })
    }

    @Test
    fun surroundingLineBreaksDoNotMakeABlockMonospace() {
        val content = "[tab]\n\nThe same old {ch:Am}fears\n\n[/tab]"
        assertEquals(false, blocks(content).single().third)
    }

    /** The text of each block, and whether it starts a new paragraph */
    private fun paragraphs(content: String): List<Pair<String, Boolean>> {
        return TabContent(content).contentBlocks.map { it.content.text to it.spaceBefore }
    }

    @Test
    fun blankLineBetweenTabLinesStartsANewVerse() {
        // from issue #181: a hymn whose verses are only separated by blank lines
        val content = "[tab]{ch:A}Rock of Ages,[/tab]\r\n[tab]let me hide my{ch:E}self[/tab]\r\n\r\n[tab]{ch:A}Not the labors[/tab]\r\n[tab]can fulfill[/tab]"
        assertEquals(
            listOf(false, false, true, false),
            paragraphs(content).map { it.second }
        )
    }

    @Test
    fun blankLineAroundTextIsKept() {
        val content = "[tab]last line[/tab]\n\nOutro text\n\n[tab]next line[/tab]\n[tab]another[/tab]"
        assertEquals(
            listOf("last line" to false, "Outro text" to true, "next line" to true, "another" to false),
            paragraphs(content)
        )
    }

    @Test
    fun leadingBlankLinesDoNotAddAGapAtTheTop() {
        assertEquals(listOf("first" to false), paragraphs("\n\n  \n[tab]first[/tab]"))
    }

    @Test
    fun emptyTabBlockKeepsTheBlankLineAroundIt() {
        assertEquals(listOf("one" to false, "two" to true), paragraphs("[tab]one[/tab]\n\n[tab][/tab]\n[tab]two[/tab]"))
    }

    @Test
    fun textOutsideTabBlocksIsNeverMonospace() {
        val content = "e|-----0-----|\nB|-----1-----|"
        assertEquals(listOf(Triple(content, false, false)), blocks(content))
    }
}

class TabContentTransposeTest {
    @Test
    fun chordsMoveUpByHalfSteps() {
        assertEquals("{ch:D} {ch:Bm} {ch:A/C#}", TabContent.transpose("{ch:C} {ch:Am} {ch:G/B}", 2, useFlats = false))
    }

    @Test
    fun chordsMoveDown() {
        assertEquals("{ch:B}", TabContent.transpose("{ch:C}", -1, useFlats = false))
    }

    @Test
    fun accidentalsFollowTheSetting() {
        assertEquals("{ch:Bb}", TabContent.transpose("{ch:A}", 1, useFlats = true))
        assertEquals("{ch:A#}", TabContent.transpose("{ch:A}", 1, useFlats = false))
    }

    @Test
    fun noTranspositionStillWritesChordsWithTheChosenAccidentals() {
        assertEquals("{ch:Bb7}", TabContent.transpose("{ch:A#7}", 0, useFlats = true))
    }

    @Test
    fun textAroundChordsIsUnchanged() {
        assertEquals("[Verse]\n{ch:D}Today is {ch:E}gonna be", TabContent.transpose("[Verse]\n{ch:C}Today is {ch:D}gonna be", 2, useFlats = false))
    }

    @Test
    fun chordChartNamesMoveWithTheSongsChords() {
        // the chart and the song's chords both move up 3 half steps, with flats
        assertEquals(
            "[tab]Bbm     6-8-8-6-6-6\nDbm     7-9-9-7-7-7[/tab]\n{ch:Bbm} {ch:Dbm}",
            TabContent.transpose("[tab]Gm      3-5-5-3-3-3\nBbm     4-6-6-4-4-4[/tab]\n{ch:Gm} {ch:Bbm}", 3, useFlats = true),
        )
    }

    @Test
    fun chordChartsWithChordTagsStayLinedUp() {
        // Radiohead, Fake Plastic Trees: the names are chord tags, and the frets one character per string
        assertEquals(
            "{ch:A#}      x13331\n{ch:A#sus4}  x13341\n{ch:E}       133231",
            TabContent.transpose("{ch:A}       x02220\n{ch:Asus4}   x02230\n{ch:Eb}      022120", 1, useFlats = false),
        )
    }
}
