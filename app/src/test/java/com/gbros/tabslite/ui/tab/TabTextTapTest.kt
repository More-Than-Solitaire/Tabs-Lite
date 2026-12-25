package com.gbros.tabslite.ui.tab

import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.click
import androidx.compose.ui.geometry.Offset
import com.gbros.tabslite.data.FontStyle
import com.gbros.tabslite.data.tab.TabContent
import com.gbros.tabslite.ui.theme.AppTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.GraphicsMode

/**
 * Tapping a tab's text, which skips to that place while following chords
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class TabTextTapTest {
    /** Shows the tab content */
    @get:Rule
    val compose = createComposeRule()

    @Test
    fun aTapOnTheWordsSaysWhichLetterAndOneOnAChordDoesNot() {
        val taps = mutableListOf<Int>()
        val chords = mutableListOf<String>()
        val block = TabContent("[tab]{ch:Em7}Today is {ch:G}gonna be the day[/tab]").contentBlocks.first { it.content.chords.isNotEmpty() }
        compose.setContent {
            AppTheme {
                TabContentBlockView(block = block, fontSizeSp = 16f, fontStyle = FontStyle.Modern, onTextTap = { taps += it }, onChordClick = { chords += it.chord })
            }
        }

        val text = compose.onNodeWithText("Today is", substring = true)
        text.performTouchInput { click(Offset(2f, height - 4f)) }
        // long enough not to be a double tap
        compose.mainClock.advanceTimeBy(1_000)
        text.performTouchInput { click(Offset(width - 4f, height - 4f)) }
        compose.mainClock.advanceTimeBy(1_000)
        assertEquals(2, taps.size)
        assertEquals(0, taps[0])
        assertTrue("tapped $taps", taps[1] > 15)

        compose.onNodeWithText("Em7").performClick()
        assertEquals(listOf("Em7"), chords)
        assertEquals(2, taps.size)
    }
}
