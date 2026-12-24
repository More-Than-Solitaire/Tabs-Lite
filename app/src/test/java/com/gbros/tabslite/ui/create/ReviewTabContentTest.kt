package com.gbros.tabslite.ui.create

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import com.gbros.tabslite.ui.theme.AppTheme
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

/** What the sheet before saving or submitting a tab says it will do */
@RunWith(RobolectricTestRunner::class)
class ReviewTabContentTest {
    /** Shows the sheet's content */
    @get:Rule
    val compose = createComposeRule()

    @Test
    fun saysWhetherTheTabIsSavedOrSubmitted() {
        var state by mutableStateOf(CreateTabUiState(isSignedIn = true, keepPrivate = true))
        compose.setContent {
            AppTheme {
                ReviewTabContent(state = state, versionDescription = "", onFixProblem = {}, onSubmit = {}, onSignIn = {}, onKeepPrivateChange = {})
            }
        }
        compose.onNodeWithText("Ready to save?").assertIsDisplayed()
        compose.onNodeWithText("Save private tab").assertExists()
        // private tabs are covered by the terms too
        compose.onNodeWithText("Terms of use").assertExists()

        state = state.copy(keepPrivate = false)

        compose.onNodeWithText("Ready to submit?").assertIsDisplayed()
        compose.onNodeWithText("Submit for review").assertExists()
        compose.onNodeWithText("Terms of use").assertExists()

        // an admin's isn't reviewed
        state = state.copy(isAdmin = true)

        compose.onNodeWithText("Ready to publish?").assertIsDisplayed()
        compose.onNodeWithText("Publish").assertExists()
    }
}
