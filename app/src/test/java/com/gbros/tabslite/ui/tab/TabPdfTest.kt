package com.gbros.tabslite.ui.tab

import com.gbros.tabslite.data.chord.ChordNotation
import com.gbros.tabslite.data.tab.TabContent
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** How a tab's text is split into lines, laid out and wrapped for a PDF */
class TabPdfTest {
    /** The PDF lines of [content]'s single block */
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
    fun monospaceColumnsCountsChordsWhereTheyAreDrawn() {
        // C and G are attached to neighboring characters, so G is pushed right past "Cmaj7 "
        val lines = linesOf("[tab]{ch:Cmaj7}a{ch:G}b\ne|---|[/tab]")
        assertEquals(listOf(0, 6), monospaceChordColumns(lines[0], ChordNotation.English))
        assertEquals(7, monospaceColumns(lines, ChordNotation.English))
    }

    @Test
    fun chordsThatWouldRunPastTheEdgeAreMovedLeft() {
        val line = linesOf("[tab]-----{ch:Am}-{ch:G}-|\ne|-------|[/tab]")[0]
        // Am at 5 and G pushed to 8 would end at 9: within 8 columns G ends at 8 and Am moves left to keep a space
        assertEquals(listOf(5, 8), monospaceChordColumns(line, ChordNotation.English))
        assertEquals(listOf(4, 7), monospaceChordColumns(line, ChordNotation.English, maxColumns = 8))
    }

    @Test
    fun aBlockThatFitsKeepsItsFontSize() {
        val lines = linesOf("[tab]${"-".repeat(40)}\n${"-".repeat(40)}[/tab]")
        val layout = layoutMonospaceBlock(lines, ChordNotation.English, charWidthPerPoint = 0.6f, availableWidth = 515f, maxFontSize = 12f, minFontSize = 7f)
        assertEquals(12f, layout.fontSize)
        assertEquals(listOf(lines), layout.chunks)
    }

    @Test
    fun aWideBlockShrinksToFitThePage() {
        val lines = linesOf("[tab]${"-".repeat(100)}\n${"-".repeat(100)}[/tab]")
        val layout = layoutMonospaceBlock(lines, ChordNotation.English, charWidthPerPoint = 0.6f, availableWidth = 515f, maxFontSize = 12f, minFontSize = 7f)
        assertEquals(515f, 100 * 0.6f * layout.fontSize, 0.01f)
        assertEquals(1, layout.chunks.size)
    }

    @Test
    fun aBlockTooWideToShrinkIsCutIntoPiecesAtTheSameColumns() {
        // 7pt at 0.6 per point fits 122 columns of 515pt, so 250 columns make three pieces
        val e = "e|" + "-0--".repeat(62)
        val b = "B|" + "--1-".repeat(62)
        val lines = linesOf("[tab]${e.substring(0, 130)}{ch:Am}${e.substring(130)}\n$b[/tab]")
        val layout = layoutMonospaceBlock(lines, ChordNotation.English, charWidthPerPoint = 0.6f, availableWidth = 515f, maxFontSize = 12f, minFontSize = 7f)

        assertEquals(7f, layout.fontSize)
        assertEquals(3, layout.chunks.size)
        for (chunk in layout.chunks) assertEquals(2, chunk.size)
        // every line is cut at the same columns
        assertEquals(listOf(e.substring(0, 122), e.substring(122, 244), e.substring(244)), layout.chunks.map { it[0].text })
        assertEquals(listOf(b.substring(0, 122), b.substring(122, 244), b.substring(244)), layout.chunks.map { it[1].text })
        // the chord goes with the piece its column is in, at its column there
        assertEquals(listOf(emptyList(), listOf("Am"), emptyList()), layout.chunks.map { chunk -> chunk[0].chords.map { it.chord } })
        assertEquals(130 - 122, layout.chunks[1][0].chords.single().start)
    }

    @Test
    fun aChordAtTheEndOfAWrappedLineIsKept() {
        val lines = linesOf("[tab]${"-".repeat(10)}{ch:G}\n${"-".repeat(10)}[/tab]")
        val chunks = monospaceChunks(lines, columnsPerChunk = 5)
        // the G starts at column 10, just past the line, so it gets a piece of its own
        assertEquals(3, chunks.size)
        assertEquals(listOf("G"), chunks[2][0].chords.map { it.chord })
        assertEquals(0, chunks[2][0].chords.single().start)
    }

    /** The pieces of [content]'s single line wrapped to [width], measuring each character of the text but trailing spaces (chords aside) as 1 wide */
    private fun wrapped(content: String, width: Int) =
        wrapLine(linesOf(content).single(), width.toFloat()) { it.text.trimEnd().length.toFloat() }

    @Test
    fun aLongLineIsWrappedBetweenWordsWithItsChords() {
        val pieces = wrapped("[tab]{ch:C}Hello darkness my {ch:G}old friend{ch:Am}[/tab]", width = 12)

        assertEquals(listOf("Hello ", "darkness my ", "old friend\u00A0"), pieces.map { it.text })
        assertEquals(listOf(listOf("C" to 0), emptyList(), listOf("G" to 0, "Am" to 10)), pieces.map { piece -> piece.chords.map { it.chord to it.start } })
    }

    @Test
    fun aWordTooLongForALineIsCut() {
        assertEquals(listOf("aaaa", "aaaa", "aa"), wrapped("[tab]aaaaaaaaaa[/tab]", width = 4).map { it.text })
    }

    @Test
    fun aLineThatFitsIsntWrapped() {
        assertEquals(listOf("Hello darkness"), wrapped("[tab]Hello darkness[/tab]", width = 14).map { it.text })
    }
}
