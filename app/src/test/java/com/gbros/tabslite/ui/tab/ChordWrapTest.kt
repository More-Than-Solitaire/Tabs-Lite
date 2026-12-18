package com.gbros.tabslite.ui.tab

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.width
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.unit.dp
import com.gbros.tabslite.data.FontStyle
import com.gbros.tabslite.data.tab.TabContent
import com.gbros.tabslite.ui.theme.AppTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * Where a line of lyrics wraps when the chords after its last word don't fit: chords over the word or right after
 * it wrap with the word, chords over a space after it wrap without it, and nothing wraps that fits
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(qualifiers = "w411dp-h891dp-xxhdpi")
class ChordWrapTest {
    /** Shows the tab content */
    @get:Rule
    val compose = createComposeRule()

    /** A line of lyrics with chords, which the tests add more chords after */
    private val line = "{ch:G}Next year all our troubles will be out of {ch:B7}sight"

    /** The top of each chord's button, by name */
    private fun chordTops(content: String, width: Int = 400): Map<String, Float> {
        val block = TabContent("[tab]$content[/tab]").contentBlocks.first { it.content.chords.isNotEmpty() }
        compose.setContent {
            AppTheme {
                Box(Modifier.width(width.dp)) {
                    TabContentBlockView(block = block, fontSizeSp = 18f, fontStyle = FontStyle.Modern, onChordClick = {})
                }
            }
        }
        return listOf("G", "B7", "E7", "A7").associateWith { compose.onNodeWithText(it).fetchSemanticsNode().boundsInRoot.top }
    }

    @Test
    fun chordsOverASpaceAfterTheWordWrapWithoutIt() {
        val tops = chordTops("$line{ch:E7} {ch:A7}{ch:D}")
        assertEquals("sight stays on the first line", tops["G"], tops["B7"])
        assertTrue("the chords over the space wrap", tops.getValue("E7") > tops.getValue("B7"))
        assertEquals(tops["E7"], tops["A7"])
    }

    @Test
    fun chordsAfterASpaceWrapWithoutTheWord() {
        val tops = chordTops("$line {ch:E7}{ch:A7}{ch:D}")
        assertEquals(tops["G"], tops["B7"])
        assertTrue(tops.getValue("E7") > tops.getValue("B7"))
    }

    @Test
    fun chordsRightAfterTheWordWrapWithIt() {
        val tops = chordTops("$line{ch:E7}{ch:A7}{ch:D}")
        assertTrue("sight wraps with its chords", tops.getValue("B7") > tops.getValue("G"))
        assertEquals(tops["B7"], tops["E7"])
    }

    @Test
    fun nothingWrapsThatFits() {
        val tops = chordTops("{ch:G}Out of {ch:B7}sight{ch:E7} {ch:A7}")
        assertEquals(setOf(tops["G"]), tops.values.toSet())
    }
}
