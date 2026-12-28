package com.gbros.tabslite.ui.common

import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import com.gbros.tabslite.data.SponsorNotice
import com.gbros.tabslite.ui.theme.AppTheme
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import kotlin.time.Instant

/** The buttons of the dialog that says who sponsors the Pro the user has. */
@RunWith(RobolectricTestRunner::class)
class SponsorNoticeDialogTest {
    /** Draws the dialog */
    @get:Rule
    val compose = createComposeRule()

    /** How often Thanks was tapped */
    private var thanks = 0

    /** Shows the dialog for Pro sponsored for one account ([isForAccount]) or for everyone */
    private fun show(isForAccount: Boolean) = compose.setContent {
        AppTheme {
            SponsorNoticeDialog(SponsorNotice(listOf("Sam"), Instant.fromEpochSeconds(1_800_000_000), listOf("1"), isForAccount), onThank = { thanks++ }, onDismiss = {})
        }
    }

    @Test
    fun whatsIncludedListsWhatProAddsAndThanksStays() {
        show(isForAccount = true)
        compose.onNodeWithText("You have Tabs Lite Pro").assertIsDisplayed()
        compose.onNodeWithText("Sync favorites, playlists, tags and saved searches").assertDoesNotExist()

        compose.onNodeWithText("What's included").performClick()

        compose.onNodeWithText("Sync favorites, playlists, tags and saved searches").assertIsDisplayed()
        compose.onNodeWithText("What's included").assertDoesNotExist()
        compose.onNodeWithText("Thanks!").performClick()
        assertEquals(1, thanks)
    }

    @Test
    fun proSponsoredForEveryoneOnlyHasThanks() {
        show(isForAccount = false)
        compose.onNodeWithText("This is a Pro feature").assertIsDisplayed()
        compose.onNodeWithText("What's included").assertDoesNotExist()
        compose.onNodeWithText("Thanks!").assertIsDisplayed()
    }
}
