package com.gbros.tabslite.ui.create

import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.unit.dp
import com.gbros.tabslite.ui.theme.AppTheme
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** The guide to writing tabs, measured with real fonts. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class TabGuideScreenTest {
    /** Draws the guide at the window size the qualifiers set. */
    @get:Rule
    val compose = createComposeRule()

    @Test
    @Config(qualifiers = "w360dp-h740dp-port")
    fun fitsAPhoneWithoutScrolling() = showsAllOfIt()

    @Test
    @Config(qualifiers = "w1280dp-h800dp-land")
    fun fitsATabletWithoutScrolling() = showsAllOfIt()

    /** Checks the guide's first and last lines are on the screen together, with room for the system bars. */
    private fun showsAllOfIt() {
        compose.setContent { AppTheme { TabGuideScreen(onNavigateBack = {}) } }
        compose.onNodeWithText("How it works").assertIsDisplayed()
        val end = compose.onNodeWithText("Not approved?", substring = true).getUnclippedBoundsInRoot().bottom
        val screen = compose.onRoot().getUnclippedBoundsInRoot().bottom
        // the status and navigation bars, which the test's window doesn't have
        assertTrue("The guide ends at $end of $screen", end <= screen - 72.dp)
    }
}
