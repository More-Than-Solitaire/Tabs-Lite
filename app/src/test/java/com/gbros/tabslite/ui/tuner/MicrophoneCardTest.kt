package com.gbros.tabslite.ui.tuner

import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import com.gbros.tabslite.ui.theme.AppTheme
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** The card asking for the microphone, measured with real fonts. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class MicrophoneCardTest {
    /** Draws the tuner at the window size the qualifiers set. */
    @get:Rule
    val compose = createComposeRule()

    @Test
    @Config(qualifiers = "w384dp-h780dp-port")
    fun largeTextLeavesTheButtonReachable() = allowsTheMicrophone()

    @Test
    @Config(qualifiers = "w740dp-h360dp-land")
    fun soItIsOnAPhoneHeldSideways() = allowsTheMicrophone()

    /** Taps the card's button with text at twice its size, scrolling to it if needed */
    private fun allowsTheMicrophone() {
        RuntimeEnvironment.setFontScale(2f)
        var asked = 0
        compose.setContent {
            AppTheme {
                TunerScreen(
                    state = TunerUiState(),
                    permission = MicrophonePermission.NotRequested,
                    onNavigateBack = {},
                    onNavigateToAccount = {},
                    onNavigateToTuningPicker = {},
                    onRequestPermission = { asked++ },
                    onOpenAppSettings = {},
                    onRetryMicrophone = {},
                    onModeChange = {},
                    onStringClick = {},
                    onPlayTone = {},
                    onA4Change = {},
                    onHapticsChange = {},
                )
            }
        }
        compose.onNodeWithText("Allow microphone").performScrollTo().assertIsDisplayed().performClick()
        assertEquals(1, asked)
    }
}
