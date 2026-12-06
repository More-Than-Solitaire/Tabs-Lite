package com.gbros.tabslite.data.tab

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class TablatureDetectorTest {
    @Test
    fun recognizesLabelledStaffLines() {
        assertTrue(TablatureDetector.isStaffLine("e|---12-10---|"))
        assertTrue(TablatureDetector.isStaffLine("G#|--5h7p5--|"))
        assertTrue(TablatureDetector.isStaffLine("Bb|--3/5-----|"))
        assertTrue(TablatureDetector.isStaffLine("  D|-----x--x--|  "))
        assertTrue(TablatureDetector.isStaffLine("E ----------0-3-"))
        assertTrue(TablatureDetector.isStaffLine("e:--(12)--~~--:"))
    }

    @Test
    fun recognizesUnlabelledStaffLines() {
        assertTrue(TablatureDetector.isStaffLine("|-----0-----|"))
        assertTrue(TablatureDetector.isStaffLine("----3--5----"))
    }

    @Test
    fun rejectsLyricsChordsAndSections() {
        assertFalse(TablatureDetector.isStaffLine("I heard there was a secret chord"))
        assertFalse(TablatureDetector.isStaffLine("Am   C   G   D"))
        assertFalse(TablatureDetector.isStaffLine("[Solo]"))
        assertFalse(TablatureDetector.isStaffLine("| C | G | Am | F |"))
        assertFalse(TablatureDetector.isStaffLine("Hal-le-lu-jah"))
        assertFalse(TablatureDetector.isStaffLine("1-2-3-4"))
        assertFalse(TablatureDetector.isStaffLine("e|--"))
        assertFalse(TablatureDetector.isStaffLine(""))
    }

    @Test
    fun findsAStaffWithItsAnnotationLines() {
        val lines = listOf(
            "[Solo]",
            "   PM------|",
            "e|-----------|",
            "B|-----------|",
            "G|--7-9------|",
            "D|-----------|",
            "    ~~~",
            "Then the lyrics continue here",
        )
        assertEquals(listOf(1..6), TablatureDetector.findTablatureRuns(lines))
    }

    @Test
    fun doesNotPullInLinesTheCallerRejects() {
        val lines = listOf(
            "    ",
            "  C       G",
            "e|-----------|",
            "B|-----------|",
        )
        assertEquals(listOf(2..3), TablatureDetector.findTablatureRuns(lines) { it != 1 })
    }

    @Test
    fun mergesStavesSeparatedByBlankLines() {
        val lines = listOf(
            "e|-----0-----|",
            "B|-----1-----|",
            "",
            "e|-----3-----|",
            "B|-----3-----|",
            "Lyrics",
            "e|-----5-----|",
            "B|-----5-----|",
        )
        assertEquals(listOf(0..4, 6..7), TablatureDetector.findTablatureRuns(lines))
    }

    @Test
    fun ignoresASingleDashedLine() {
        val lines = listOf("Verse", "--------------", "More lyrics")
        assertEquals(emptyList<IntRange>(), TablatureDetector.findTablatureRuns(lines))
    }
}
