package com.gbros.tabslite.utilities

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.shadows.ShadowSystemClock
import java.time.Duration

/** How the app asks for the microphone permission after earlier answers */
@RunWith(RobolectricTestRunner::class)
class MicrophoneTest {
    /** The app context, which the permission request functions take */
    private val context: Context = ApplicationProvider.getApplicationContext()

    @Test
    fun theFirstRequestGoesStraightToAndroid() {
        assertEquals(MicrophoneRequest.Direct, microphoneRequest(rationale = false, blocked = false))
    }

    @Test
    fun afterOneRefusalTheAppExplainsFirst() {
        assertFalse(androidStoppedAsking(rationaleBefore = false, rationaleAfter = true, answerMs = 2_000, unclearRefusals = 0))
        assertEquals(MicrophoneRequest.ExplainFirst, microphoneRequest(rationale = true, blocked = false))
    }

    @Test
    fun afterTwoRefusalsTheAppSendsToSettings() {
        assertTrue(androidStoppedAsking(rationaleBefore = true, rationaleAfter = false, answerMs = 2_000, unclearRefusals = 0))
        assertEquals(MicrophoneRequest.OpenSettings, microphoneRequest(rationale = false, blocked = true))
    }

    @Test
    fun dismissingTheFirstDialogAsksAgain() {
        assertFalse(androidStoppedAsking(rationaleBefore = false, rationaleAfter = false, answerMs = 2_000, unclearRefusals = 1))
    }

    @Test
    fun dismissingTheSecondDialogStillExplainsFirst() {
        assertFalse(androidStoppedAsking(rationaleBefore = true, rationaleAfter = true, answerMs = 2_000, unclearRefusals = 0))
    }

    @Test
    fun aRefusalWithNoDialogMeansAndroidStoppedAsking() {
        assertTrue(androidStoppedAsking(rationaleBefore = false, rationaleAfter = false, answerMs = NO_DIALOG_ANSWER_MS - 1, unclearRefusals = 1))
    }

    @Test
    fun aSecondSlowUnclearRefusalInARowMeansAndroidStoppedAsking() {
        assertTrue(isUnclearRefusal(rationaleBefore = false, rationaleAfter = false))
        assertFalse(isUnclearRefusal(rationaleBefore = false, rationaleAfter = true))
        assertFalse(isUnclearRefusal(rationaleBefore = true, rationaleAfter = false))
        assertTrue(
            androidStoppedAsking(rationaleBefore = false, rationaleAfter = false, answerMs = 2_000, unclearRefusals = UNCLEAR_REFUSALS_BLOCKED)
        )
    }

    @Test
    fun aSlowRefusalWithNoDialogReachesSettingsOnTheSecondTry() {
        // Android had already stopped asking, but was slow to say so: the first refusal looks like a dismissal
        context.recordMicrophonePermissionAsked()
        ShadowSystemClock.advanceBy(Duration.ofSeconds(2))
        context.onMicrophonePermissionRefused()
        assertEquals(MicrophoneRequest.Direct, context.microphoneRequest())

        // the second one in a row sends the user to settings
        context.recordMicrophonePermissionAsked()
        ShadowSystemClock.advanceBy(Duration.ofSeconds(2))
        context.onMicrophonePermissionRefused()
        assertEquals(MicrophoneRequest.OpenSettings, context.microphoneRequest())

        // allowing it there starts over
        context.onMicrophonePermissionGranted()
        context.recordMicrophonePermissionAsked()
        ShadowSystemClock.advanceBy(Duration.ofSeconds(2))
        context.onMicrophonePermissionRefused()
        assertEquals(MicrophoneRequest.Direct, context.microphoneRequest())
    }

    @Test
    fun aDismissedDialogLeavesTheNextRequestDirect() {
        context.recordMicrophonePermissionAsked()
        ShadowSystemClock.advanceBy(Duration.ofSeconds(2))
        context.onMicrophonePermissionRefused()

        assertEquals(MicrophoneRequest.Direct, context.microphoneRequest())
    }

    @Test
    fun aLapsedGrantAsksAndroidAgain() {
        // Android refused without showing its dialog, so the app sends the user to settings
        context.recordMicrophonePermissionAsked()
        context.onMicrophonePermissionRefused()
        assertEquals(MicrophoneRequest.OpenSettings, context.microphoneRequest())

        // the user allowed it there; once that lapses, the app asks Android again
        context.onMicrophonePermissionGranted()
        assertEquals(MicrophoneRequest.Direct, context.microphoneRequest())
    }
}
