package com.gbros.tabslite.ui.settings

import android.app.Application
import android.provider.Settings
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.assertIsOn
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.test.core.app.ApplicationProvider
import com.gbros.tabslite.data.PageTurnerMode
import com.gbros.tabslite.data.ReviewPushStatus
import com.gbros.tabslite.testing.TestApp
import com.gbros.tabslite.ui.common.LocalSignInPromptViewModel
import org.junit.Assert.assertEquals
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
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

/** The settings' touch targets, and what a locked one says */
@RunWith(RobolectricTestRunner::class)
class AdvancedSettingsScreenTest {
    /** Shows the screen */
    @get:Rule(order = 1)
    val compose = createComposeRule()

    /** Whose account the popup asks about; signed out */
    @get:Rule(order = 0)
    val app = TestApp()

    @Test
    fun chordNameOptionsAreTallEnoughToTap() {
        compose.setContent {
            AppTheme {
                Screen(AdvancedSettingsUiState(), onPageTurnerModeChange = {})
            }
        }
        for (name in listOf("English", "German", "Do Re Mi")) {
            compose.onNode(isSelectable() and hasText(name, substring = true)).assertHeightIsAtLeast(48.dp)
        }
    }

    @Test
    fun aLockedPageTurnerModeSaysItNeedsProAndIsntPicked() {
        val picked = mutableListOf<PageTurnerMode>()
        compose.setContent {
            CompositionLocalProvider(LocalSignInPromptViewModel provides app::newSignInPromptViewModel) {
                AppTheme { Screen(AdvancedSettingsUiState(pageTurnerMode = PageTurnerMode.Off, isPlus = false, proAvailable = true), onPageTurnerModeChange = { picked += it }) }
            }
        }

        compose.onNodeWithText("Off").performScrollTo().performClick()
        compose.onNodeWithText("Page down").performClick()

        compose.onNodeWithText("Page turner support is a Pro feature").assertExists()
        compose.onNodeWithText("Sign in with Google").assertExists()
        assertEquals(emptyList<PageTurnerMode>(), picked)
    }

    @Test
    @Config(sdk = [34]) // has the notification permission
    fun blockedReviewNotificationsOpenAndroidsSettings() {
        val changes = mutableListOf<Boolean>()
        compose.setContent {
            AppTheme { Screen(AdvancedSettingsUiState(signedIn = true, reviewNotifications = ReviewPushStatus.Blocked), onReviewNotificationsChange = { changes += it }) }
        }
        compose.onNodeWithText("Review notifications").performScrollTo().performClick()

        assertEquals("they start once allowed", listOf(true), changes)
        assertEquals(Settings.ACTION_APP_NOTIFICATION_SETTINGS, shadowOf(ApplicationProvider.getApplicationContext<Application>()).nextStartedActivity.action)
    }

    @Test
    fun reviewSettingsShowTheirStateAndTurnOff() {
        val changes = mutableListOf<String>()
        compose.setContent {
            AppTheme {
                Screen(
                    AdvancedSettingsUiState(signedIn = true, reviewNotifications = ReviewPushStatus.On, showReviewEmails = true, reviewEmails = true),
                    onReviewNotificationsChange = { changes += "notifications $it" }, onReviewEmailsChange = { changes += "emails $it" },
                )
            }
        }
        compose.onNodeWithText("Review notifications").performScrollTo().assertIsOn().performClick()
        compose.onNodeWithText("Review emails").performScrollTo().assertIsOn().performClick()
        assertEquals(listOf("notifications false", "emails false"), changes)
    }

    @Test
    fun reviewEmailsCantBeTappedUntilTheyAreKnown() {
        compose.setContent { AppTheme { Screen(AdvancedSettingsUiState(signedIn = true, showReviewEmails = true, reviewEmails = null)) } }
        compose.onNodeWithText("Review emails").performScrollTo().assertIsNotEnabled()
        compose.onNodeWithText("Review notifications").assertDoesNotExist()
    }

    /** The screen showing [state], whose other changes do nothing */
    @Composable
    private fun Screen(
        state: AdvancedSettingsUiState,
        onPageTurnerModeChange: (PageTurnerMode) -> Unit = {},
        onReviewNotificationsChange: (Boolean) -> Unit = {},
        onReviewEmailsChange: (Boolean) -> Unit = {},
    ) {
        AdvancedSettingsScreen(
            state = state,
            hasMicrophone = true,
            onNavigateBack = {},
            onAppThemeChange = {},
            onAutoscrollModeChange = {},
            onAutoscrollButtonOpacityChange = {},
            onImmersiveModeChange = {},
            onVolumeKeysSetSpeedChange = {},
            onPageTurnerModeChange = onPageTurnerModeChange,
            onNavigateToAccount = {},
            onChordNotationChange = {},
            onAdminModeChange = {},
            onKeepPlayHistoryChange = {},
            onClearPlayHistory = {},
            onReviewNotificationsChange = onReviewNotificationsChange,
            onNotificationsDenied = {},
            onReviewEmailsChange = onReviewEmailsChange,
        )
    }
}
