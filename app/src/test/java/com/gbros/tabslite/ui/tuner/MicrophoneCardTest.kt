package com.gbros.tabslite.ui.tuner

import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import com.gbros.tabslite.data.tuner.TuningPresets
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
    fun largeTextLeavesTheButtonInSight() = allowsTheMicrophone()

    @Test
    @Config(qualifiers = "w740dp-h360dp-land")
    fun soItIsOnAPhoneHeldSideways() = allowsTheMicrophone()

    @Test
    @Config(qualifiers = "w740dp-h360dp-land")
    fun favoriteTuningsLeaveRoomForItHeldSideways() = allowsTheMicrophone(TunerUiState(favorites = listOf(TuningPresets.GUITAR_STANDARD)))

    /** Taps the card's button, which shows without scrolling, with text at twice its size */
    private fun allowsTheMicrophone(state: TunerUiState = TunerUiState()) {
        RuntimeEnvironment.setFontScale(2f)
        var asked = 0
        compose.setContent {
            AppTheme {
                TunerScreen(
                    state = state,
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
                    onSelectFavorite = {},
                    onSendFeedback = { _, _, _ -> },
                    onUserMessageShown = {},
                )
            }
        }
        compose.onNodeWithText("Allow microphone").assertIsDisplayed().performClick()
        assertEquals(1, asked)
    }
}
