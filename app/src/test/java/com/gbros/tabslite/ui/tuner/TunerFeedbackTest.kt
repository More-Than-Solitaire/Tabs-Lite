package com.gbros.tabslite.ui.tuner

import android.net.Uri
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.platform.UriHandler
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import com.gbros.tabslite.ui.theme.AppTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.GraphicsMode

/** Send feedback in the tuner's menu: the form, or an email in the edition without accounts. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE) // the form takes a screenshot, which draws the screen
class TunerFeedbackTest {
    /** Draws the tuner. */
    @get:Rule
    val compose = createComposeRule()

    /** The links the tuner opened */
    private val opened = mutableListOf<String>()

    /** Shows the tuner in an edition with accounts or not, and taps Send feedback in its menu */
    private fun tapSendFeedback(accountsAvailable: Boolean) {
        compose.setContent {
            CompositionLocalProvider(LocalUriHandler provides object : UriHandler {
                override fun openUri(uri: String) { opened += uri }
            }) {
                AppTheme {
                    TunerScreen(
                        state = TunerUiState(accountsAvailable = accountsAvailable),
                        permission = MicrophonePermission.NotRequested,
                        onNavigateBack = {},
                        onNavigateToAccount = {},
                        onNavigateToTuningPicker = {},
                        onRequestPermission = {},
                        onOpenAppSettings = {},
                        onRetryMicrophone = {},
                        onModeChange = {},
                        onStringClick = {},
                        onPlayTone = {},
                        onA4Change = {},
                        onHapticsChange = {},
                        onSelectFavorite = {},
                        onSendFeedback = { _, _, _ -> },
                        onUserMessageShown = {},
                    )
                }
            }
        }
        compose.onNodeWithContentDescription("More options").performClick()
        compose.onNodeWithText("Send feedback").performClick()
    }

    @Test
    fun withAccountsTheFormOpens() {
        tapSendFeedback(accountsAvailable = true)

        compose.onNodeWithText("What happened?").assertIsDisplayed()
        assertEquals(emptyList<String>(), opened)
    }

    @Test
    fun withoutAccountsItsAnEmailThatSaysItsAboutTheTuner() {
        tapSendFeedback(accountsAvailable = false)

        val email = Uri.decode(opened.single())
        assertTrue(email, email.startsWith("mailto:") && email.contains("Screen: Tuner"))
    }
}
