package com.gbros.tabslite.ui.search

import android.net.Uri
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.platform.UriHandler
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import com.gbros.tabslite.data.history.Recent
import com.gbros.tabslite.ui.theme.AppTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.GraphicsMode

/** A saved search's menu, and its Send feedback: the form, or an email in the edition without accounts */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE) // the form takes a screenshot, which draws the screen
class SavedSearchMenuTest {
    /** Draws the saved search's name and menu */
    @get:Rule
    val compose = createComposeRule()

    /** The links the menu opened */
    private val opened = mutableListOf<String>()

    /** Shows the saved search of played songs in an edition with accounts or not, and opens its menu */
    private fun openMenu(accountsAvailable: Boolean) {
        val saved = SavedSearchUiState(id = 1, name = "Campfire")
        compose.setContent {
            CompositionLocalProvider(LocalUriHandler provides object : UriHandler {
                override fun openUri(uri: String) { opened += uri }
            }) {
                AppTheme {
                    SavedSearchHeader(
                        state = SearchUiState(saved = saved, recent = Recent.Played, accountsAvailable = accountsAvailable),
                        saved = saved,
                        onSaveAsNew = {},
                        actions = SavedSearchActions(),
                    )
                }
            }
        }
        compose.onNodeWithContentDescription("More options").performClick()
    }

    /** Taps Send feedback in the menu of a saved search */
    private fun tapSendFeedback(accountsAvailable: Boolean) {
        openMenu(accountsAvailable)
        compose.onNodeWithText("Send feedback").performClick()
    }

    @Test
    fun thePlayHistoryIsOnlyChangedInTheSettings() {
        openMenu(accountsAvailable = true)

        compose.onNodeWithText("Rename").assertIsDisplayed()
        compose.onNodeWithText("Keep play history").assertDoesNotExist()
        compose.onNodeWithText("Clear play history").assertDoesNotExist()
    }

    @Test
    fun withAccountsTheFormOpens() {
        tapSendFeedback(accountsAvailable = true)

        compose.onNodeWithText("What happened?").assertIsDisplayed()
        assertEquals(emptyList<String>(), opened)
    }

    @Test
    fun withoutAccountsItsAnEmailThatSaysItsAboutASavedSearch() {
        tapSendFeedback(accountsAvailable = false)

        val email = Uri.decode(opened.single())
        assertTrue(email, email.startsWith("mailto:") && email.contains("Screen: Saved search"))
    }
}
