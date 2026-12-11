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

@RunWith(RobolectricTestRunner::class)
class MicrophoneTest {
    private val context: Context = ApplicationProvider.getApplicationContext()

    @Test
    fun theFirstRequestGoesStraightToAndroid() {
        assertEquals(MicrophoneRequest.Direct, microphoneRequest(rationale = false, blocked = false))
    }

    @Test
    fun afterOneRefusalTheAppExplainsFirst() {
        assertFalse(androidStoppedAsking(rationaleBefore = false, rationaleAfter = true, answerMs = 2_000))
        assertEquals(MicrophoneRequest.ExplainFirst, microphoneRequest(rationale = true, blocked = false))
    }

    @Test
    fun afterTwoRefusalsTheAppSendsToSettings() {
        assertTrue(androidStoppedAsking(rationaleBefore = true, rationaleAfter = false, answerMs = 2_000))
        assertEquals(MicrophoneRequest.OpenSettings, microphoneRequest(rationale = false, blocked = true))
    }

    @Test
    fun dismissingTheFirstDialogAsksAgain() {
        assertFalse(androidStoppedAsking(rationaleBefore = false, rationaleAfter = false, answerMs = 2_000))
    }

    @Test
    fun dismissingTheSecondDialogStillExplainsFirst() {
        assertFalse(androidStoppedAsking(rationaleBefore = true, rationaleAfter = true, answerMs = 2_000))
    }

    @Test
    fun aRefusalWithNoDialogMeansAndroidStoppedAsking() {
        assertTrue(androidStoppedAsking(rationaleBefore = false, rationaleAfter = false, answerMs = NO_DIALOG_ANSWER_MS - 1))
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
