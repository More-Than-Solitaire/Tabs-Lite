package com.gbros.tabslite.data.tab.editor

import com.gbros.tabslite.data.tab.TabTuning
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue
import kotlin.test.Test

/** Tests of [TabStaff] */
class TabStaffTest {

    /** The top three strings of a staff, with a few frets on them */
    private val staff = listOf(
        "e|-----0-----|",
        "B|---1---1---|",
        "G|--2-----2--|",
    )

    @Test
    fun stringNamesComeFromTheTuningHighestFirst() {
        assertEquals(listOf("e", "B", "G", "D", "A", "E"), TabStaff.stringNames(TabTuning.Standard.strings))
        assertEquals(listOf("E", "B", "G", "D", "A", "D"), TabStaff.stringNames(TabTuning.DropD.strings))
        assertEquals(listOf("d", "A", "F#", "D", "A", "D").map { it.padEnd(2) }, TabStaff.stringNames(TabTuning.OpenD.strings))
        assertEquals(listOf("eb", "Bb", "Gb", "Db", "Ab", "Eb"), TabStaff.stringNames(TabTuning.HalfStepDown.strings))
    }

    @Test
    fun staffsHaveAsManyStringsAsTheTuning() {
        val bass = TabStaff.emptyStaff(TabStaff.stringNames(listOf("E", "A", "D", "G")), width = 4)
        assertEquals(listOf("G|----|", "D|----|", "A|----|", "E|----|"), bass)
        val sevenString = TabStaff.emptyStaff(TabStaff.stringNames(listOf("B", "E", "A", "D", "G", "B", "E")))
        assertEquals(7, sevenString.size)
        assertTrue(sevenString.all { TabStaff.isStringLine(it) })
        // names of different widths still line up
        val openD = TabStaff.emptyStaff(TabStaff.stringNames(TabTuning.OpenD.strings))
        assertEquals(1, openD.map { it.indexOf('|') }.distinct().size)
    }

    @Test
    fun aStaffIsTheRunOfStringLinesAroundALine() {
        val lines = staff + "" + staff
        assertEquals(0..2, TabStaff.staffOf(lines, 1))
        assertEquals(4..6, TabStaff.staffOf(lines, 6))
    }

    @Test
    fun writingAFretOverwritesADash() {
        val edit = TabStaff.writeFret(staff, StaffCursor(0, 3), 5)
        assertEquals("e|-5---0-----|", edit.lines[0])
        assertEquals(staff.drop(1), edit.lines.drop(1))
        assertEquals(StaffCursor(0, 3), edit.cursor)
    }

    @Test
    fun aTwoDigitFretTakesTheNextDashWhenItsFree() {
        val edit = TabStaff.writeFret(staff, StaffCursor(1, 2), 12)
        assertEquals("B|12-1---1---|", edit.lines[1])
        assertEquals(staff[0], edit.lines[0])
    }

    @Test
    fun aTwoDigitFretWidensTheColumnOnEveryStringWhenTheNextCellIsTaken() {
        // the cell after the last column is the closing bar
        val edit = TabStaff.writeFret(staff, StaffCursor(0, 12), 12)
        assertEquals(listOf("e|-----0----12|", "B|---1---1----|", "G|--2-----2---|"), edit.lines)
    }

    @Test
    fun writingOverATwoDigitFretClearsItsSecondDigit() {
        val twelve = TabStaff.writeFret(staff, StaffCursor(1, 2), 12).lines
        assertEquals("B|3--1---1---|", TabStaff.writeFret(twelve, StaffCursor(1, 2), 3).lines[1])
        assertEquals(staff[1], TabStaff.clear(twelve, StaffCursor(1, 2)).lines[1])
    }

    @Test
    fun aFretBesideAnotherIsKeptApart() {
        val five = TabStaff.writeFret(staff, StaffCursor(0, 3), 5).lines
        val after = TabStaff.writeFret(five, StaffCursor(0, 4), 7)
        assertEquals("e|-5-7--0-----|", after.lines[0])
        assertEquals(StaffCursor(0, 5), after.cursor)
        assertEquals(1, after.lines.map { it.length }.distinct().size)

        val before = TabStaff.writeFret(five, StaffCursor(0, 2), 7)
        assertEquals("e|7-5---0-----|", before.lines[0])
        assertEquals(StaffCursor(0, 2), before.cursor)

        // the second digit of a two-digit fret can still be changed
        val twelve = TabStaff.writeFret(staff, StaffCursor(1, 2), 12).lines
        assertEquals("B|13-1---1---|", TabStaff.writeFret(twelve, StaffCursor(1, 3), 3).lines[1])
    }

    @Test
    fun aTwoDigitFretIsKeptApartFromTheNext() {
        val one = TabStaff.writeFret(staff, StaffCursor(1, 3), 1)
        assertEquals("B|-1-1---1---|", one.lines[1])
        assertEquals("B|-12-1---1---|", TabStaff.writeFret(one.lines, one.cursor, 12).lines[1])
    }

    @Test
    fun insertingAndDeletingAColumnKeepsTheStaffAligned() {
        val inserted = TabStaff.insertColumn(staff, StaffCursor(1, 2)).lines
        assertEquals(listOf("e|------0-----|", "B|----1---1---|", "G|---2-----2--|"), inserted)
        assertEquals(staff, TabStaff.deleteColumn(inserted, StaffCursor(0, 2)).lines)
    }

    @Test
    fun aBarLineGoesOnEveryString() {
        val edit = TabStaff.addBar(staff, StaffCursor(0, 7))
        assertEquals(listOf("e|-----|0-----|", "B|---1-|--1---|", "G|--2--|---2--|"), edit.lines)
        assertEquals(StaffCursor(0, 8), edit.cursor)
    }

    @Test
    fun theCursorStaysOnCellsWithNotes() {
        assertEquals(StaffCursor(0, 2), TabStaff.clamp(staff, StaffCursor(0, 0)))
        assertEquals(StaffCursor(2, 12), TabStaff.clamp(staff, StaffCursor(5, 40)))
    }

    @Test
    fun movingRightPastTheEndAddsAColumn() {
        val edit = TabStaff.move(staff, StaffCursor(0, 12), columns = 1)
        assertEquals(listOf("e|-----0------|", "B|---1---1----|", "G|--2-----2---|"), edit.lines)
        assertEquals(StaffCursor(0, 13), edit.cursor)
    }

    @Test
    fun movingBetweenStringsKeepsTheColumn() {
        assertEquals(StaffCursor(2, 5), TabStaff.move(staff, StaffCursor(0, 5), columns = 0, strings = 2).cursor)
    }

    /** A guitar staff with a note on its top and bottom strings, its strings named [names] (highest first) */
    private fun guitar(vararg names: String) = names.mapIndexed { i, name -> name + if (i == 0 || i == 5) "|--${i}--|" else "|-----|" }

    @Test
    fun changingTheTuningRenamesTheStrings() {
        val standard = guitar("e", "B", "G", "D", "A", "E")
        assertEquals(guitar("E", "B", "G", "D", "A", "D"), TabStaff.renameStrings(standard, TabTuning.Standard.strings, TabTuning.DropD.strings))
        // names stay as wide as each other, so the strings line up
        assertEquals(guitar("d ", "A ", "F#", "D ", "A ", "D "), TabStaff.renameStrings(standard, TabTuning.Standard.strings, TabTuning.OpenD.strings))
        assertEquals(standard, TabStaff.renameStrings(guitar("d ", "A ", "F#", "D ", "A ", "D "), TabTuning.OpenD.strings, TabTuning.Standard.strings))
    }

    @Test
    fun changingTheInstrumentKeepsTheLowestStrings() {
        val standard = guitar("e", "B", "G", "D", "A", "E")
        val bass = listOf("G|-----|", "D|-----|", "A|-----|", "E|--5--|")
        assertEquals(bass, TabStaff.renameStrings(standard, TabTuning.Standard.strings, TabTuning.BassStandard.strings))
        assertEquals(listOf("e|-----|", "B|-----|") + bass, TabStaff.renameStrings(bass, TabTuning.BassStandard.strings, TabTuning.Standard.strings))
        // a bass staff in a guitar tab is still a whole staff
        assertEquals(listOf("e|-----|", "B|-----|") + bass, TabStaff.renameStrings(bass, TabTuning.Standard.strings, TabTuning.Standard.strings))
        assertEquals(listOf("C |-----|", "HH|-----|", "S |-----|", "B |--5--|"), TabStaff.renameStrings(bass, TabTuning.BassStandard.strings, TabStaff.DRUM_LINES))
    }

    @Test
    fun renamingLeavesWhatDoesntFitTheTuning() {
        val from = TabTuning.Standard.strings
        // a riff on two of the strings
        assertEquals(listOf("A|--3--|", "D|--0--|"), TabStaff.renameStrings(listOf("A|--3--|", "E|--0--|"), from, TabTuning.DropD.strings))
        assertEquals(listOf("A|--3--|", "E|--0--|"), TabStaff.renameStrings(listOf("A|--3--|", "E|--0--|"), from, TabTuning.BassStandard.strings))
        // two staves, with and without a line between them
        val standard = guitar("e", "B", "G", "D", "A", "E")
        val dropD = guitar("E", "B", "G", "D", "A", "D")
        assertEquals(dropD + "" + dropD, TabStaff.renameStrings(standard + "" + standard, from, TabTuning.DropD.strings))
        assertEquals(dropD + dropD, TabStaff.renameStrings(standard + standard, from, TabTuning.DropD.strings))
        // strings without names get them
        assertEquals(dropD, TabStaff.renameStrings(guitar("", "", "", "", "", ""), from, TabTuning.DropD.strings))
    }

    @Test
    fun onlyWrittenStavesHaveNotes() {
        assertTrue(TabStaff.hasNotes(staff))
        assertTrue(TabStaff.hasNotes(listOf("HH|--x--|")))
        assertFalse(TabStaff.hasNotes(TabStaff.emptyStaff(TabStaff.stringNames(TabTuning.Standard.strings))))
        assertFalse(TabStaff.hasNotes(TabStaff.emptyStaff(TabStaff.stringNames(TabStaff.DRUM_LINES))))
    }
}
