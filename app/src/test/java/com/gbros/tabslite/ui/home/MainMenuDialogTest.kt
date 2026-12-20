package com.gbros.tabslite.ui.home

import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

/** Which ways to support the app [MainMenuDialog] offers in each edition */
@RunWith(RobolectricTestRunner::class)
class MainMenuDialogTest {
    /** Shows the menu */
    @get:Rule
    val compose = createComposeRule()

    /** Shows the menu, with a link to Tabs Lite Pro unless [withPro] is false (the free software edition) */
    private fun show(withPro: Boolean) {
        compose.setContent {
            MainMenuDialog(
                onDismissRequest = {},
                onNavigateToAccount = if (withPro) ({}) else null,
                showLeaveReview = withPro,
                onCreateTabClicked = {},
                onImportTabClicked = {},
                onExportPlaylistsClicked = {},
                onImportPlaylistsClicked = {},
                onNavigateToTuner = {},
                onNavigateToAdvancedSettings = {},
                onSendFeedbackClicked = {},
            )
        }
    }

    @Test
    fun offersProWithoutDonateWhereThereIsPro() {
        // two buttons asking for support side by side was one too many (ANDROID-70)
        show(withPro = true)
        compose.onNodeWithText("Tabs Lite Pro").assertIsDisplayed()
        compose.onNodeWithText("Donate").assertDoesNotExist()
    }

    @Test
    fun offersDonateWithoutPro() {
        show(withPro = false)
        compose.onNodeWithText("Donate").assertIsDisplayed()
        compose.onNodeWithText("Tabs Lite Pro").assertDoesNotExist()
    }
}
