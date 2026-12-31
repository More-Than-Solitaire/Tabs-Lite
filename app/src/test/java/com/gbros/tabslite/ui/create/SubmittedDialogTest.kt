package com.gbros.tabslite.ui.create

import android.Manifest
import android.app.Application
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.test.core.app.ApplicationProvider
import com.gbros.tabslite.LoadingState
import com.gbros.tabslite.ui.theme.AppTheme
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import java.lang.reflect.Proxy

/** The dialog after submitting a tab or fix: what it says and offers, and where closing it goes */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34]) // has the notification permission
class SubmittedDialogTest {
    /** Shows the dialog */
    @get:Rule
    val compose = createComposeRule()

    /** What the dialog did, in order */
    private val events = mutableListOf<String>()

    /** Actions that only note their names in [events] */
    private val actions = Proxy.newProxyInstance(CreateTabActions::class.java.classLoader, arrayOf(CreateTabActions::class.java)) { proxy, method, args ->
        when (method.name) {
            "hashCode" -> System.identityHashCode(proxy)
            "equals" -> proxy === args?.firstOrNull()
            else -> {
                events += method.name
                null
            }
        }
    } as CreateTabActions

    /** Shows the dialog for something just submitted in [mode] */
    private fun show(mode: CreateTabMode, offersNotification: Boolean = true, getsReviewEmails: Boolean = true) = compose.setContent {
        AppTheme {
            SubmittedDialog(
                CreateTabUiState(mode = mode, submissionStatus = LoadingState.Success, createdTabId = "42", offersNotification = offersNotification, getsReviewEmails = getsReviewEmails),
                actions, onBack = { events += "back" }, onOpenTab = { events += "open $it" },
            )
        }
    }

    @Test
    fun aFixOffersANotificationBesidesTheEmail() {
        show(CreateTabMode.SuggestFix)
        compose.onNodeWithText("Get notified when it's reviewed?").assertExists()
        compose.onNodeWithText("your fix is submitted", substring = true).assertExists()
        compose.onNodeWithText("We'll email you", substring = true).assertExists()

        compose.onNodeWithText("Not now").performClick()
        assertEquals(listOf("back"), events)
    }

    @Test
    fun withoutEmailsItDoesntMentionOne() {
        show(CreateTabMode.SuggestFix, getsReviewEmails = false)
        compose.onNodeWithText("Turn on notifications to hear", substring = true).assertExists()
        compose.onNodeWithText("email", substring = true, ignoreCase = true).assertDoesNotExist()
    }

    @Test
    fun aTabOffersItTooAndThenOpensTheTab() {
        show(CreateTabMode.NewTab)
        compose.onNodeWithText("your tab is submitted", substring = true).assertExists()
        compose.onNodeWithText("Not now").performClick()
        assertEquals(listOf("open 42"), events)
        compose.onNodeWithText("Get notified when it's reviewed?").assertDoesNotExist()
    }

    @Test
    fun notifyMeTurnsThemOnWhenAndroidAlreadyAllowsThem() {
        shadowOf(ApplicationProvider.getApplicationContext<Application>()).grantPermissions(Manifest.permission.POST_NOTIFICATIONS)
        show(CreateTabMode.SuggestFix)
        compose.onNodeWithText("Notify me").performClick()
        assertEquals(listOf("turnOnNotifications", "back"), events)
    }

    @Test
    fun withNothingToOfferItSaysWhatItAlwaysDid() {
        show(CreateTabMode.SuggestFix, offersNotification = false)
        compose.onNodeWithText("Fix submitted").assertExists()
        compose.onNodeWithText("Notify me").assertDoesNotExist()
    }
}
