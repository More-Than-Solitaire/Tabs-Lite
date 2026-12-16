package com.gbros.tabslite.utilities

import androidx.compose.foundation.background
import androidx.compose.foundation.focusable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.focusTarget
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toPixelMap
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performKeyInput
import androidx.compose.ui.test.pressKey
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.launch
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** The ring a TV draws around the focused control. Each control here is 100px square, one above the other. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(qualifiers = "w400dp-h800dp-mdpi")
class FocusRingTest {
    @get:Rule
    val compose = createComposeRule()

    private val first = FocusRequester()
    private val second = FocusRequester()
    private val page = FocusRequester()
    private lateinit var scrollTo: (Int) -> Unit

    private fun showControls() = compose.setContent {
        val scroll = rememberScrollState()
        val scope = rememberCoroutineScope()
        scrollTo = { scope.launch { scroll.scrollTo(it) } }
        Box(Modifier.testTag("screen").size(100.dp, 200.dp).background(Color.White).focusRing(Color.Red)) {
            Column(Modifier.focusRequester(page).noFocusRing().focusTarget().verticalScroll(scroll)) {
                Box(Modifier.testTag("first").size(100.dp).focusRequester(first).focusable())
                Box(Modifier.size(100.dp).focusRequester(second).focusable())
                Box(Modifier.height(200.dp))
            }
        }
    }

    /** The rows the ring covers down the middle of the screen: its top and bottom edges */
    private fun ringRows(): List<Int> {
        compose.waitForIdle()
        val pixels = compose.onNodeWithTag("screen").captureToImage().toPixelMap()
        return (0 until pixels.height).filter { pixels[pixels.width / 2, it] == Color.Red }
    }

    @Test
    fun thereIsNoRingUntilSomethingHasFocus() {
        showControls()
        assertEquals(emptyList<Int>(), ringRows())
    }

    @Test
    fun theRingFollowsTheRemote() {
        showControls()
        compose.runOnIdle { first.requestFocus() }
        assertEquals(listOf(0, 1, 2, 97, 98, 99), ringRows())

        compose.onNodeWithTag("first").performKeyInput { pressKey(Key.DirectionDown) }
        assertEquals(listOf(100, 101, 102, 197, 198, 199), ringRows())
    }

    @Test
    fun theRingMovesWithTheControlAsItScrolls() {
        showControls()
        compose.runOnIdle { second.requestFocus() }
        compose.runOnIdle { scrollTo(50) }
        assertEquals(listOf(50, 51, 52, 147, 148, 149), ringRows())
    }

    @Test
    fun thereIsNoRingAroundAPageThatOnlyScrolls() {
        showControls()
        compose.runOnIdle { page.requestFocus() }
        assertEquals(emptyList<Int>(), ringRows())

        compose.runOnIdle { first.requestFocus() }
        assertEquals(listOf(0, 1, 2, 97, 98, 99), ringRows())

        compose.runOnIdle { page.requestFocus() }
        assertEquals(emptyList<Int>(), ringRows())
    }
}
