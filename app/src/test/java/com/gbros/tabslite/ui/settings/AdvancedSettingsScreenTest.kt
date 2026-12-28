package com.gbros.tabslite.ui.settings

import androidx.compose.ui.test.assertHeightIsAtLeast
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isSelectable
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.unit.dp
import com.gbros.tabslite.ui.theme.AppTheme
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

/** The settings' touch targets */
@RunWith(RobolectricTestRunner::class)
class AdvancedSettingsScreenTest {
    /** Shows the screen */
    @get:Rule
    val compose = createComposeRule()

    @Test
    fun chordNameOptionsAreTallEnoughToTap() {
        compose.setContent {
            AppTheme {
                AdvancedSettingsScreen(
                    state = AdvancedSettingsUiState(),
                    hasMicrophone = true,
                    onNavigateBack = {},
                    onAppThemeChange = {},
                    onAutoscrollModeChange = {},
                    onAutoscrollButtonOpacityChange = {},
                    onImmersiveModeChange = {},
                    onVolumeKeysSetSpeedChange = {},
                    onPageTurnerModeChange = {},
                    onNavigateToAccount = {},
                    onNavigateToSignIn = {},
                    onChordNotationChange = {},
                    onAdminModeChange = {},
                    onKeepPlayHistoryChange = {},
                    onClearPlayHistory = {},
                )
            }
        }
        for (name in listOf("English", "German", "Do Re Mi")) {
            compose.onNode(isSelectable() and hasText(name, substring = true)).assertHeightIsAtLeast(48.dp)
        }
    }
}
