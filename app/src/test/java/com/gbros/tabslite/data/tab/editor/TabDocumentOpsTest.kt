package com.gbros.tabslite.data.tab.editor

import org.junit.Assert.assertEquals
import org.junit.Test

class TabDocumentOpsTest {

    private val first = LineAddress(0, 0)

    private fun doc(vararg lines: EditorLine) = TabDocument(listOf(EditorBlock(true, lines.toList())))

    private fun TabDocument.line(address: LineAddress = first) = blocks[address.block].lines[address.line]

    @Test
    fun typingBeforeChordShiftsIt() {
        val d = doc(ChordLine("hello world", listOf(PlacedChord(6, "G")))).editLineText(first, "hello big world")
        assertEquals(PlacedChord(10, "G"), (d.line() as ChordLine).chords.single())
    }

    @Test
    fun typingAfterChordKeepsIt() {
        val d = doc(ChordLine("hello world", listOf(PlacedChord(0, "C")))).editLineText(first, "hello world!")
        assertEquals(PlacedChord(0, "C"), (d.line() as ChordLine).chords.single())
    }

    @Test
    fun typingAtEndPutsTextUnderTrailingChord() {
        val d = doc(ChordLine("Even if the ", listOf(PlacedChord(12, "F")))).editLineText(first, "Even if the s")
        assertEquals(PlacedChord(12, "F"), (d.line() as ChordLine).chords.single())
    }

    @Test
    fun deletingChordCharacterClampsToEditStart() {
        val d = doc(ChordLine("abcdef", listOf(PlacedChord(3, "G"), PlacedChord(5, "D")))).editLineText(first, "abf")
        assertEquals(listOf(PlacedChord(2, "G"), PlacedChord(2, "D")), (d.line() as ChordLine).chords)
    }

    @Test
    fun addMoveRenameRemoveChord() {
        var d = doc(ChordLine("abc"))
        d = d.addChord(first, 2, " Am ")
        d = d.addChord(first, 0, "C")
        assertEquals(listOf(PlacedChord(0, "C"), PlacedChord(2, "Am")), (d.line() as ChordLine).chords)
        d = d.moveChord(first, 0, -1)
        assertEquals(PlacedChord(0, "C"), (d.line() as ChordLine).chords[0])
        d = d.moveChord(first, 0, 3)
        assertEquals(listOf(PlacedChord(2, "Am"), PlacedChord(3, "C")), (d.line() as ChordLine).chords)
        d = d.renameChord(first, 0, "A{m}")
        assertEquals(PlacedChord(2, "Am"), (d.line() as ChordLine).chords[0])
        d = d.removeChord(first, 0)
        assertEquals(listOf(PlacedChord(3, "C")), (d.line() as ChordLine).chords)
        assertEquals(d, d.addChord(first, 1, " {} "))
    }

    @Test
    fun splitAndMergeCarryChords() {
        val original = doc(ChordLine("hello world", listOf(PlacedChord(0, "C"), PlacedChord(6, "G"))))
        val split = original.splitLine(first, 6)
        assertEquals(ChordLine("hello ", listOf(PlacedChord(0, "C"))), split.line(first))
        assertEquals(ChordLine("world", listOf(PlacedChord(0, "G"))), split.line(LineAddress(0, 1)))
        assertEquals(original, split.mergeWithPrevious(LineAddress(0, 1)))
    }

    @Test
    fun mergeAcrossBlocksAndDeleteEmptyBlock() {
        val d = TabDocument(listOf(EditorBlock(false, listOf(ChordLine("a"))), EditorBlock(true, listOf(ChordLine("b")))))
        val merged = d.mergeWithPrevious(LineAddress(1, 0))
        assertEquals(TabDocument(listOf(EditorBlock(false, listOf(ChordLine("ab"))))), merged)
        assertEquals(merged, merged.mergeWithPrevious(first))
    }

    @Test
    fun deletingLastLineLeavesEmptyDocument() {
        assertEquals(TabDocument.empty(), doc(ChordLine("x")).deleteLine(first))
    }

    @Test
    fun insertSectionAddsHeaderThenEmptyLine() {
        val d = doc(ChordLine("x")).insertSectionAfter(first, "Chorus")
        assertEquals(listOf(ChordLine("x"), ChordLine("[Chorus]"), ChordLine("")), d.blocks[0].lines)
    }

    @Test
    fun rawLinesEditVerbatim() {
        val d = doc(RawLine("e|--0--|")).editLineText(first, "e|--3--|").addChord(first, 0, "C")
        assertEquals(RawLine("e|--3--|"), d.line())
    }
}
