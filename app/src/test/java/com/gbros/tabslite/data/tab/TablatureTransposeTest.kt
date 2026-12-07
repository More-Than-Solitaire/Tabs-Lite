package com.gbros.tabslite.data.tab

import org.junit.Assert.assertEquals
import org.junit.Test

class TablatureTransposeTest {
    private fun transpose(vararg lines: String, halfSteps: Int) = TablatureTranspose.transpose(lines.joinToString("\n"), halfSteps).split('\n')

    @Test
    fun fretsMoveOnTheSameString() {
        assertEquals(
            listOf("e|---5---7---|", "B|-3---3-----|"),
            transpose("e|---3---5---|", "B|-1---1-----|", halfSteps = 2),
        )
    }

    @Test
    fun aFretThatGetsWiderWidensTheColumnOnEveryString() {
        assertEquals(
            listOf("e|--11--|", "B|--10--|", "G|------|"),
            transpose("e|--9--|", "B|--8--|", "G|-----|", halfSteps = 2),
        )
    }

    @Test
    fun aFretThatGetsNarrowerIsPaddedSoTheColumnKeepsItsWidth() {
        assertEquals(
            listOf("e|--8---|", "B|--7---|"),
            transpose("e|--10--|", "B|--9---|", halfSteps = -2),
        )
    }

    @Test
    fun overlappingColumnsAcrossStringsStayLinedUp() {
        // the B string's 9 sits in the first column of the e string's 10, so the whole column grows to fit 11
        assertEquals(
            listOf("e|--12---|", "B|--11---|", "G|-------|"),
            transpose("e|--10--|", "B|--9---|", "G|------|", halfSteps = 2),
        )
    }

    @Test
    fun tabTagsAreKeptAndColumnsAreMeasuredWithoutThem() {
        assertEquals(
            listOf("[tab]e|--11-|", "B|--10-|[/tab]"),
            transpose("[tab]e|--9-|", "B|--8-|[/tab]", halfSteps = 2),
        )
    }

    /** Renames chords one half step up, with sharps, like `Chord.transposeChord` */
    private val upOne = mapOf("G" to "G#", "B" to "C", "C" to "C#", "Cm" to "C#m", "Am" to "A#m")

    @Test
    fun chordChartRowsAreTransposedAsChordShapesAndRenamed() {
        // Radiohead, Creep: each row is its own chord shape, renamed to match the song's chords
        assertEquals(
            listOf("G#      4-6-6-5-4-4", "C       8-10-10-9-8-8", "C#      9-11-11-10-9-9", "C#m     9-11-11-9-9-9"),
            TablatureTranspose.transpose(
                listOf("G       3-5-5-4-3-3", "B       7-9-9-8-7-7", "C       8-10-10-9-8-8", "Cm      8-10-10-8-8-8").joinToString("\n"),
                halfSteps = 1,
            ) { upOne.getValue(it) }.split('\n'),
        )
    }

    @Test
    fun chordChartRowsGoAnOctaveLowerWhenTheirFretsAllowIt() {
        assertEquals(listOf("G  3-5-5-4-3-3"), TablatureTranspose.transpose("A  5-7-7-6-5-5", halfSteps = 10) { "G" }.split('\n'))
        // an open string can't go lower, so this shape goes up
        assertEquals(listOf("G  x-10-12-12-11-10"), TablatureTranspose.transpose("A  x-0-2-2-1-0", halfSteps = 10) { "G" }.split('\n'))
    }

    @Test
    fun chordChartRowsWrittenOneCharacterPerStringKeepThatForm() {
        assertEquals(listOf("[tab]A#m x13321[/tab]"), TablatureTranspose.transpose("[tab]Am  x02210[/tab]", halfSteps = 1) { upOne.getValue(it) }.split('\n'))
        // until a fret reaches 10
        assertEquals(listOf("Bb  x-x-8-10-11-10"), TablatureTranspose.transpose("D   xx0232", halfSteps = 8) { "Bb" }.split('\n'))
    }

    @Test
    fun chordTagsInChordChartRowsAreLeftForTheChordTransposer() {
        // the space after the tag is measured with the name it'll get, so the frets stay where they were
        assertEquals(listOf("{ch:G} 4-6-6-5-4-4"), TablatureTranspose.transpose("{ch:G}  3-5-5-4-3-3", halfSteps = 1) { "G#" }.split('\n'))
    }

    @Test
    fun aRowThatLooksLikeAChordShapeNextToTablatureIsAString() {
        val result = TablatureTranspose.transpose("e|--3--|\nB 1-3-1-3-1-3", halfSteps = 2) { "renamed" }.split('\n')
        assertEquals("e|--5--|", result[0])
        assertEquals("B 3-5-3-5-3-5", result[1])
    }

    @Test
    fun largeShiftsGoAnOctaveLowerWhenTheFretsAllowIt() {
        // up 10 half steps is the same note as down 2
        assertEquals(listOf("e|--3--5--|"), transpose("e|--5--7--|", halfSteps = 10))
    }

    @Test
    fun openStringsKeepALargeShiftGoingUp() {
        assertEquals(listOf("e|--10--12--|"), transpose("e|--0--2--|", halfSteps = 10))
    }

    @Test
    fun negativeShiftsThatWouldGoBelowZeroGoUpInstead() {
        // down 1 from an open string is up 11
        assertEquals(listOf("e|--11--13--|"), transpose("e|--0--2--|", halfSteps = -1))
        assertEquals(listOf("e|--2--4--|"), transpose("e|--3--5--|", halfSteps = -1))
    }

    @Test
    fun techniquesAndMutedNotesAreKept() {
        assertEquals(
            listOf("e|--5h7p5--7/9--x--(7)--|"),
            transpose("e|--3h5p3--5/7--x--(5)--|", halfSteps = 2),
        )
    }

    @Test
    fun repeatCountsAreNotFrets() {
        assertEquals(listOf("e|--5--| x4"), transpose("e|--3--| x4", halfSteps = 2))
        assertEquals(listOf("e|--5--|(4x)"), transpose("e|--3--|(4x)", halfSteps = 2))
    }

    @Test
    fun chordTagsInsideALineStayNextToTheirNotes() {
        assertEquals(listOf("e|--{ch:Em7}11--|", "B|--10--|"), transpose("e|--{ch:Em7}9--|", "B|--8--|", halfSteps = 2))
        assertEquals(listOf("e|--11--{ch:G}5--|", "B|--10--3--|"), transpose("e|--9--{ch:G}3--|", "B|--8--1--|", halfSteps = 2))
    }

    @Test
    fun lyricsAndChordsAreLeftAlone() {
        val content = listOf(
            "[Verse 1]",
            "[tab]{ch:C}Hello 3-4 {ch:G}world[/tab]",
            "Capo on 2",
            "Intro: 1-2-3-4",
            "e|--3--|",
        )
        assertEquals(content.dropLast(1) + "e|--5--|", transpose(*content.toTypedArray(), halfSteps = 2))
    }

    @Test
    fun noTranspositionLeavesTheContentUnchanged() {
        val content = "e|--10--|\nB|--9---|"
        assertEquals(content, TablatureTranspose.transpose(content, 0))
        assertEquals(content, TablatureTranspose.transpose(content, 12))
    }

    @Test
    fun windowsLineEndingsAreKept() {
        assertEquals(
            "e|--11-|\r\nB|--10-|\r\nlyrics",
            TablatureTranspose.transpose("e|--9-|\r\nB|--8-|\r\nlyrics", 2),
        )
    }

    @Test
    fun separateStavesAreLinedUpSeparatelyButShareOneShift() {
        assertEquals(
            listOf("e|--11-|", "", "e|--2--|"),
            transpose("e|--9-|", "", "e|--0--|", halfSteps = 2),
        )
    }
}
