package com.gbros.tabslite.ui.tab

import com.gbros.tabslite.data.chord.ChordNotation
import com.gbros.tabslite.data.tab.TabContent
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class TabPdfTest {
    private fun linesOf(content: String) = TabContent(content).contentBlocks.single().content.pdfLines()

    @Test
    fun aChordAtTheEndOfALineStaysOnThatLine() {
        // the G is attached to the line break after "here", so it's at the end of the first line
        val lines = linesOf("[tab]{ch:C}Lyrics here{ch:G}\n{ch:Am}next line[/tab]")

        assertEquals(listOf("Lyrics here", "next line"), lines.map { it.text })
        assertEquals(listOf("C", "G"), lines[0].chords.map { it.chord })
        assertEquals(listOf(0, "Lyrics here".length), lines[0].chords.map { it.start })
        assertEquals(listOf("Am"), lines[1].chords.map { it.chord })
        assertEquals(listOf(0), lines[1].chords.map { it.start })
    }

    @Test
    fun everyChordIsOnExactlyOneLine() {
        val content = TabContent("[tab]{ch:A}one{ch:B}\n{ch:C}two{ch:D}\n\n{ch:E}three{ch:F}[/tab]").contentBlocks.single().content
        assertEquals(content.chords.map { it.chord }, content.pdfLines().flatMap { line -> line.chords.map { it.chord } })
    }

    @Test
    fun aChordOnTablatureIsAtItsColumn() {
        val lines = linesOf("[tab]e|-{ch:Am}--0--{ch:G}3--|\nB|---1--0--|[/tab]")

        assertEquals("e|---0--3--|", lines[0].text)
        assertEquals(listOf(3, 8), lines[0].chords.map { it.start })
        assertTrue(lines[1].chords.isEmpty())
    }

    @Test
    fun monospaceColumnsCountsChordsPastTheEndOfTheLine() {
        val lines = linesOf("[tab]ab{ch:Cmaj7}\ne|---|[/tab]")
        // the chord sits at column 2 and is 5 characters wide
        assertEquals(7, monospaceColumns(lines, ChordNotation.English))
    }

    @Test
    fun aBlockThatFitsKeepsItsFontSize() {
        assertEquals(12f, monospaceFontSize(columns = 40, charWidthPerPoint = 0.6f, availableWidth = 515f, maxFontSize = 12f))
    }

    @Test
    fun aWideBlockShrinksToFitThePage() {
        val size = monospaceFontSize(columns = 120, charWidthPerPoint = 0.6f, availableWidth = 515f, maxFontSize = 12f)
        assertEquals(515f, 120 * 0.6f * size, 0.01f)
    }
}
