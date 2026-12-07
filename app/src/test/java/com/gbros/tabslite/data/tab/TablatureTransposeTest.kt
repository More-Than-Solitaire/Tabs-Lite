package com.gbros.tabslite.data.tab

import org.junit.Assert.assertEquals
import org.junit.Test

class TablatureTransposeTest {
    /** Transpose [lines] as one `[tab]` block */
    private fun transpose(vararg lines: String, halfSteps: Int) =
        TablatureTranspose.transpose("[tab]" + lines.joinToString("\n") + "[/tab]", halfSteps).removePrefix("[tab]").removeSuffix("[/tab]").split('\n')

    private fun transposeRaw(vararg lines: String, halfSteps: Int) = TablatureTranspose.transpose(lines.joinToString("\n"), halfSteps).split('\n')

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
            transposeRaw("[tab]e|--9-|", "B|--8-|[/tab]", halfSteps = 2),
        )
    }

    @Test
    fun stringNamesFollowedBySpacesAreNotFrets() {
        assertEquals(
            listOf("G     5-7--7--6--5-5", "B     9-11-11-10-9-9"),
            transpose("G     3-5-5-4-3-3", "B     7-9-9-8-7-7", halfSteps = 2),
        )
    }

    @Test
    fun staveLinesWithoutBarsAreTablature() {
        assertEquals(listOf("E:--2-7h9--", "---5---7---"), transpose("E:--0-5h7--", "---3---5---", halfSteps = 2))
    }

    @Test
    fun chordChartsOutsideATabBlockAreLeftAlone() {
        val chart = arrayOf("G     3-5-5-4-3-3", "Cm    8-10-10-8-8-8")
        assertEquals(chart.toList(), transposeRaw(*chart, halfSteps = 2))
    }

    @Test
    fun tablatureOutsideATabBlockIsLeftAlone() {
        assertEquals(listOf("e|--3--|", "B|--1--|"), transposeRaw("e|--3--|", "B|--1--|", halfSteps = 2))
    }

    @Test
    fun aTabBlockCanHoldSeveralStaves() {
        assertEquals(
            listOf("[tab]e|--5--|", "", "e|--7--|[/tab]", "e|--3--|"),
            transposeRaw("[tab]e|--3--|", "", "e|--5--|[/tab]", "e|--3--|", halfSteps = 2),
        )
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
            "[tab]e|--3--|[/tab]",
        )
        assertEquals(content.dropLast(1) + "[tab]e|--5--|[/tab]", transposeRaw(*content.toTypedArray(), halfSteps = 2))
    }

    @Test
    fun noTranspositionLeavesTheContentUnchanged() {
        val content = "[tab]e|--10--|\nB|--9---|[/tab]"
        assertEquals(content, TablatureTranspose.transpose(content, 0))
        assertEquals(content, TablatureTranspose.transpose(content, 12))
    }

    @Test
    fun windowsLineEndingsAreKept() {
        assertEquals(
            "[tab]e|--11-|\r\nB|--10-|[/tab]\r\nlyrics",
            TablatureTranspose.transpose("[tab]e|--9-|\r\nB|--8-|[/tab]\r\nlyrics", 2),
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
