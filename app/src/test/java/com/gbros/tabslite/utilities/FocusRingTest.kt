package com.gbros.tabslite.utilities

import android.graphics.Bitmap
import android.graphics.Canvas
import android.view.View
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
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.platform.testTag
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
    /** Shows the controls */
    @get:Rule
    val compose = createComposeRule()

    /** Focuses the first control */
    private val first = FocusRequester()

    /** Focuses the second control */
    private val second = FocusRequester()

    /** Focuses the scrolling page the controls are on, which has no ring */
    private val page = FocusRequester()

    /** Scrolls the page to the given pixel; set by [showControls] */
    private lateinit var scrollTo: (Int) -> Unit

    /** The view the controls are drawn in; set by [showControls] */
    private lateinit var view: View

    /** Shows two focusable controls on a scrolling page inside a red [focusRing] */
    private fun showControls() = compose.setContent {
        view = LocalView.current
        val scroll = rememberScrollState()
        val scope = rememberCoroutineScope()
        scrollTo = { scope.launch { scroll.scrollTo(it) } }
        Box(Modifier.size(100.dp, 200.dp).background(Color.White).focusRing(Color.Red)) {
            Column(Modifier.focusRequester(page).noFocusRing().focusTarget().verticalScroll(scroll)) {
                Box(Modifier.testTag("first").size(100.dp).focusRequester(first).focusable())
                Box(Modifier.size(100.dp).focusRequester(second).focusable())
                Box(Modifier.height(200.dp))
            }
        }
    }

    /** The rows the ring covers down the middle of the screen (its top and bottom edges), drawn from [view] */
    private fun ringRows(): List<Int> = compose.runOnIdle {
        val image = Bitmap.createBitmap(view.width, view.height, Bitmap.Config.ARGB_8888)
        view.draw(Canvas(image))
        (0 until 200).filter { image.getPixel(50, it) == Color.Red.toArgb() }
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
