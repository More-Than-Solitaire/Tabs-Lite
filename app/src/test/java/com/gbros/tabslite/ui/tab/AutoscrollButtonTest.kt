package com.gbros.tabslite.ui.tab

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.click
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.hasAnyDescendant
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithContentDescription
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.unit.dp
import com.gbros.tabslite.ui.theme.AppTheme
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** The size of [AutoscrollFloatingActionButton], and when its controls hide */
@RunWith(RobolectricTestRunner::class)
class AutoscrollButtonTest {
    /** Shows the button */
    @get:Rule
    val compose = createComposeRule()

    @Test
    @Config(qualifiers = "w780dp-h360dp-land")
    fun thePauseButtonKeepsItsSizeOnAPhoneInLandscape() {
        compose.setContent {
            AppTheme {
                AutoscrollFloatingActionButton(
                    sliderValue = 0.5f, paused = false, onValueChange = {}, onValueChangeFinished = {}, onButtonClick = {}, offersFollowChords = true,
                )
            }
        }

        val bounds = compose.onNode(hasClickAction() and hasAnyDescendant(hasContentDescription("Pause")), useUnmergedTree = true).getUnclippedBoundsInRoot()

        assertEquals(56.dp, bounds.bottom - bounds.top)
    }

    /** Shows the autoscroll controls over an area tagged "tab", running unless [paused] */
    private fun showControls(paused: () -> Boolean = { false }) {
        compose.mainClock.autoAdvance = false
        compose.setContent {
            AppTheme {
                val controls = rememberAutoscrollControlsReveal(running = !paused())
                Box(Modifier.fillMaxSize().testTag("tab").revealsAutoscrollControls(controls))
                AutoscrollFloatingActionButton(
                    sliderValue = 0.5f, paused = paused(), onValueChange = {}, onValueChangeFinished = {}, onButtonClick = {},
                    offersFollowChords = true, revealed = controls.revealed,
                )
            }
        }
        compose.mainClock.advanceTimeBy(500)
    }

    /** Checks whether the speed slider and the mode buttons are there; the pause button always has to be */
    private fun assertControlsShown(shown: Boolean) {
        val count = if (shown) 1 else 0
        compose.onAllNodesWithContentDescription("Autoscroll speed").assertCountEquals(count)
        compose.onAllNodesWithContentDescription("Scroll at a set speed").assertCountEquals(count)
        compose.onNodeWithContentDescription("Pause").assertIsDisplayed()
    }

    @Test
    fun onlyThePauseButtonStaysAMomentAfterAutoscrollStarts() {
        showControls()
        assertControlsShown(true)

        compose.mainClock.advanceTimeBy(4_000)

        assertControlsShown(false)
    }

    @Test
    fun touchingTheTabBringsTheControlsBackForAMoment() {
        showControls()
        compose.mainClock.advanceTimeBy(4_000)

        compose.onNodeWithTag("tab").performTouchInput { click(Offset(20f, 20f)) }
        compose.waitForIdle()
        compose.mainClock.advanceTimeBy(500)
        assertControlsShown(true)

        compose.mainClock.advanceTimeBy(4_000)
        assertControlsShown(false)
    }

    @Test
    fun startingAgainShowsTheControls() {
        var paused by mutableStateOf(false)
        showControls { paused }
        compose.mainClock.advanceTimeBy(4_000)

        paused = true
        compose.waitForIdle()
        compose.mainClock.advanceTimeBy(1_000)
        paused = false
        compose.waitForIdle()
        compose.mainClock.advanceTimeBy(1_000)

        assertControlsShown(true)
    }
}
