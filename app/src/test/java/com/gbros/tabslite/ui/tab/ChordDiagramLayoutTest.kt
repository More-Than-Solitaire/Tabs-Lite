package com.gbros.tabslite.ui.tab

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** Where [chordDiagramLayout] puts the strings, frets, notes and labels of a chord diagram */
class ChordDiagramLayoutTest {
    /** The layout of a 6-string, 3-fret diagram in a [width] by [height] box, in pixels */
    private fun guitar(width: Float = 1080f, height: Float = 630f, bottomLabels: Boolean = true) = chordDiagramLayout(
        width = width,
        height = height,
        stringCount = 6,
        fretCount = 3,
        labelBand = 63f,
        sideBand = 45f,
        showBottomLabels = bottomLabels,
    )

    @Test
    fun gridIsCentredInTheBox() {
        val layout = guitar()
        assertEquals(1080f / 2, (layout.stringX.first() + layout.stringX.last()) / 2, 0.01f)
    }

    @Test
    fun stringOneIsOnTheRight() {
        val layout = guitar()
        assertEquals(layout.stringX.last(), layout.stringX(1))
        assertEquals(layout.stringX.first(), layout.stringX(6))
    }

    @Test
    fun rowsAreCentredBetweenTheirFrets() {
        val layout = guitar()
        assertEquals((layout.fretY[0] + layout.fretY[1]) / 2, layout.rowCenterY(1), 0.01f)
        assertEquals((layout.fretY[2] + layout.fretY[3]) / 2, layout.rowCenterY(3), 0.01f)
    }

    @Test
    fun labelsSitInTheirBandsInsideTheBox() {
        val layout = guitar()
        assertEquals(63f / 2, layout.topLabelY, 0.01f)
        assertEquals(layout.fretY.last() + 63f / 2, layout.bottomLabelY, 0.01f)
        assertEquals(630f - 63f / 2, layout.bottomLabelY, 0.01f)
        // the fret numbers are left of the notes hanging off the lowest string, and inside the box
        assertTrue(layout.fretLabelX + 45f / 2 <= layout.stringX.first() - layout.noteDiameter / 2 + 0.01f)
        assertTrue(layout.fretLabelX - 45f / 2 >= -0.01f)
    }

    @Test
    fun notesFitBetweenStringsAndFrets() {
        val layout = guitar()
        val stringSpacing = layout.stringX[1] - layout.stringX[0]
        val fretSpacing = layout.fretY[1] - layout.fretY[0]
        assertTrue(layout.noteDiameter < stringSpacing)
        assertTrue(layout.noteDiameter < fretSpacing)
    }

    @Test
    fun narrowBoxStillFitsTheFretNumbers() {
        // a pinned chord: 80 x 100 dp at 2.625x
        val layout = chordDiagramLayout(210f, 262.5f, 6, 3, labelBand = 39f, sideBand = 27f, showBottomLabels = false)
        assertTrue(layout.fretLabelX - 27f / 2 >= -0.01f)
        assertTrue(layout.stringX.last() + layout.noteDiameter / 2 <= 210f - 27f)
    }

    @Test
    fun fourStringsStayInsideAPinnedChord() {
        val layout = chordDiagramLayout(210f, 262.5f, 4, 3, labelBand = 47f, sideBand = 27f, showBottomLabels = false)
        assertEquals(4, layout.stringX.size)
        assertTrue(layout.fretLabelX - 27f / 2 >= -0.01f)
        assertTrue(layout.fretLabelX + 27f / 2 <= layout.stringX.first() - layout.noteDiameter / 2 + 0.01f)
        assertTrue(layout.stringX.last() + layout.noteDiameter / 2 <= 210f - 27f + 0.01f)
        assertTrue(layout.noteDiameter < layout.stringX[1] - layout.stringX[0])
    }

    @Test
    fun sevenStringsInAPinnedChordDoNotOverlapTheFretNumbers() {
        val layout = chordDiagramLayout(210f, 262.5f, 7, 3, labelBand = 47f, sideBand = 27f, showBottomLabels = false)
        assertTrue(layout.fretLabelX - 27f / 2 >= -0.01f)
        assertTrue(layout.fretLabelX + 27f / 2 <= layout.stringX.first() - layout.noteDiameter / 2 + 0.01f)
        assertTrue(layout.stringX.last() + layout.noteDiameter / 2 <= 210f - 27f + 0.01f)
    }
}
