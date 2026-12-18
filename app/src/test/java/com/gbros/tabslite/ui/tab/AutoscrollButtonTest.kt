package com.gbros.tabslite.ui.tab

import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.hasAnyDescendant
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.unit.dp
import com.gbros.tabslite.ui.theme.AppTheme
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** The size of [AutoscrollFloatingActionButton] */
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
                    sliderValue = 0.5f, paused = false, onValueChange = {}, onValueChangeFinished = {}, onButtonClick = {}, canFollowChords = true,
                )
            }
        }

        val bounds = compose.onNode(hasClickAction() and hasAnyDescendant(hasContentDescription("Pause")), useUnmergedTree = true).getUnclippedBoundsInRoot()

        assertEquals(56.dp, bounds.bottom - bounds.top)
    }
}
