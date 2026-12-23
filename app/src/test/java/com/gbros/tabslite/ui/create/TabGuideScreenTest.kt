package com.gbros.tabslite.ui.create

import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import com.gbros.tabslite.ui.theme.AppTheme
import org.junit.Assert.assertEquals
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
    @Config(qualifiers = "w360dp-h640dp-port")
    fun everyPageFitsASmallPhone() = goesThroughThePages()

    @Test
    @Config(qualifiers = "w740dp-h360dp-land")
    fun everyPageFitsAPhoneHeldSideways() = goesThroughThePages()

    @Test
    @Config(qualifiers = "w1280dp-h800dp-land")
    fun everyPageFitsATablet() = goesThroughThePages()

    /** Goes from page to page, checking the last sentence of each shows without scrolling, and back to the editor from the last */
    private fun goesThroughThePages() {
        var closed = 0
        compose.setContent { AppTheme { TabGuideScreen(onNavigateBack = { closed++ }) } }
        compose.onNodeWithText("Place the cursor before a word", substring = true).assertIsDisplayed()
        compose.onNodeWithText("Next").performClick()
        compose.onNodeWithText("Write the whole tab, or say which part it is.").assertIsDisplayed()
        compose.onNodeWithText("Next").performClick()
        compose.onNodeWithText("Turn off Keep private", substring = true).assertIsDisplayed()
        assertEquals(0, closed)
        compose.onNodeWithText("Start writing").performClick()
        assertEquals(1, closed)
    }
}
