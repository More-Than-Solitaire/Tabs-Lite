package com.gbros.tabslite.ui.tab

import androidx.compose.foundation.layout.Column
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PixelMap
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.toPixelMap
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.text.rememberTextMeasurer
import com.gbros.tabslite.ui.theme.AppTheme
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** The chord button drawn from a shared layout is the size and shape of the one that lays out its own text, and acts like it */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(qualifiers = "w411dp-h891dp-xxhdpi")
class ChordButtonTest {
    /** Shows the buttons */
    @get:Rule
    val compose = createComposeRule()

    @Test
    fun drawsTheSameAsAButtonOfText() {
        val clicks = mutableListOf<String>()
        compose.setContent {
            AppTheme {
                val measurer = rememberTextMeasurer()
                val name = measurer.measure("F#m7", chordNameStyle(18f, null))
                Column {
                    for (highlighted in listOf(false, true)) {
                        ChordButton(Modifier.testTag("text $highlighted"), text = "F#m7", fontSizeSp = 18f, highlighted = highlighted) {}
                        ChordButton(name, Modifier.testTag("shared $highlighted"), highlighted = highlighted) { clicks += "shared $highlighted" }
                    }
                }
            }
        }

        for (highlighted in listOf(false, true)) {
            val text = compose.onNodeWithTag("text $highlighted").captureToImage().toPixelMap()
            val shared = compose.onNodeWithTag("shared $highlighted").captureToImage().toPixelMap()
            assertEquals(text.width to text.height, shared.width to shared.height)
            assertEquals("highlighted $highlighted", text.ink(), shared.ink())
            assertEquals("highlighted $highlighted", text.darkest(), shared.darkest())
        }

        compose.onNodeWithTag("shared true").performClick()
        assertEquals(listOf("shared true"), clicks)
        // TalkBack and the tests find a chord by its name
        assertEquals(4, compose.onAllNodes(hasText("F#m7")).fetchSemanticsNodes().size)
    }

    /** The darkest color drawn, which in the light theme is the text's */
    private fun PixelMap.darkest(): Color = (0 until height).flatMap { y -> (0 until width).map { x -> this[x, y] } }.minBy { it.luminance() }

    /** Which pixels differ from the top left one, the background, as one row of characters per row of pixels */
    private fun PixelMap.ink(): String = (0 until height).joinToString("\n") { y ->
        (0 until width).joinToString("") { x -> if (this[x, y] == this[0, 0]) "." else "#" }
    }
}
