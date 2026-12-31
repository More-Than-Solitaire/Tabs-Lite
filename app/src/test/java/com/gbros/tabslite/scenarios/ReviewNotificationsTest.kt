package com.gbros.tabslite.scenarios

import com.gbros.tabslite.Edition
import com.gbros.tabslite.LoadingState
import com.gbros.tabslite.data.PushPermission
import com.gbros.tabslite.data.ReviewPushStatus
import com.gbros.tabslite.data.tab.TabDifficulty
import com.gbros.tabslite.data.tab.TabTuning
import com.gbros.tabslite.testing.FakeTabsBackend
import com.gbros.tabslite.testing.TestApp
import com.gbros.tabslite.testing.TestCreateTabScreen
import kotlinx.coroutines.async
import kotlinx.coroutines.test.TestScope
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

/** Being told when moderators have reviewed a tab or fix: the offer after submitting, the settings, and which account's answers reach this device */
@RunWith(RobolectricTestRunner::class)
class ReviewNotificationsTest {
    /** The app, in its full edition */
    @get:Rule
    val app = TestApp()

    /** Suggests a fix to a published tab as the signed in user, and returns the editor, showing that it was submitted */
    private fun TestApp.submitFix(): TestCreateTabScreen {
        val tab = backend.addTab("Wonderwall", content = "[Verse]\nWrong words", difficulty = "novice")
        val editor = newSuggestFix(tab.songId, tab.tabId)
        editor.typeContent("[Verse]\nRight words")
        settle()
        editor.submitTab()
        assertEquals(LoadingState.Success, editor.state.shown().submissionStatus)
        return editor
    }

    /** Submits a new version of a song as the signed in user, [private] or to be reviewed */
    private fun TestApp.submitTab(private: Boolean): TestCreateTabScreen {
        val song = backend.addTab("Yesterday")
        val editor = newCreateTab(song.songId)
        editor.typeContent("[Verse]\n{ch:F}Yesterday")
        editor.difficultyUpdated(TabDifficulty.novice)
        editor.tuningUpdated(TabTuning.Standard)
        editor.keepPrivateUpdated(private)
        settle()
        editor.submitTab()
        assertEquals(LoadingState.Success, editor.state.shown().submissionStatus)
        return editor
    }

    /** The user allows notifications and turns these on in the settings */
    private fun TestApp.turnOn() {
        push.allowed = PushPermission.Allowed
        newAdvancedSettings().setReviewNotifications(true)
        settle()
    }

    /** Whether a push message to [uid] would be shown on this device now */
    private fun TestApp.shows(uid: String): Boolean {
        val shows = TestScope(dispatcher).async { reviewNotifications.isForThisDevice(uid) }
        settle()
        return shows.getCompleted()
    }

    /** How the user's tries to turn the notifications on went, as counted */
    private fun TestApp.optIns() = metrics.named("review_notifications.opt_in").map { it.attributes["platform"] to it.attributes["outcome"] }

    @Test
    fun theDialogAfterAFixOffersANotificationThatTurnsThemOn() = app.scenario {
        signIn("alice")
        val editor = submitFix()
        assertTrue(editor.state.shown().offersNotification)
        assertTrue("it says an email comes too", editor.state.shown().getsReviewEmails)
        assertEquals("nothing is registered before the user agrees", emptyMap<String, String>(), accountServer.pushDevices)
        assertFalse(push.isRegistered)

        push.allowed = PushPermission.Allowed
        editor.turnOnNotifications()

        assertEquals(ReviewPushStatus.On, newAdvancedSettings().state.shown().reviewNotifications)
        assertEquals(mapOf("device-1" to "alice"), accountServer.pushDevices)
        assertEquals(listOf<Any>("android" to "granted"), optIns())
        // the dialog that's closing doesn't change, but the next one doesn't ask
        assertTrue(editor.state.shown().offersNotification)
        assertFalse(submitFix().state.shown().offersNotification)
    }

    @Test
    fun aTabSentForReviewOffersANotificationButAPrivateOneDoesnt() = app.scenario {
        signIn("alice")
        assertTrue(submitTab(private = false).state.shown().offersNotification)
        assertFalse(submitTab(private = true).state.shown().offersNotification)
    }

    @Test
    fun nothingIsOfferedForWhatAnAdminPublishes() = app.scenario {
        signInAsAdmin("alice")
        assertFalse(submitFix().state.shown().offersNotification)
        assertFalse(submitTab(private = false).state.shown().offersNotification)
    }

    @Test
    fun nothingIsOfferedWhereNotificationsAreBlockedOrMissing() = app.scenario {
        signIn("alice")
        push.allowed = PushPermission.Blocked
        comeToForeground()
        assertFalse(submitFix().state.shown().offersNotification)

        push.available = false
        restart()
        val settings = newAdvancedSettings().state.shown()
        assertNull(settings.reviewNotifications)
        assertTrue("emails don't need them", settings.showReviewEmails)
        assertFalse(submitFix().state.shown().offersNotification)
    }

    @Test
    fun theDialogDoesntPromiseAnEmailThatIsOffOrUnknown() = app.scenario {
        signIn("alice")
        accountServer.withoutReviewEmails += "alice"
        assertFalse(submitFix().state.shown().getsReviewEmails)
    }

    @Test
    fun notAllowingThemLeavesThemOff() = app.scenario {
        signIn("alice")
        val editor = submitFix()
        editor.onNotificationsDenied()

        assertEquals(ReviewPushStatus.Off, newAdvancedSettings().state.shown().reviewNotifications)
        assertEquals(emptyMap<String, String>(), accountServer.pushDevices)
        assertEquals(listOf<Any>("android" to "denied"), optIns())
    }

    @Test
    fun blockedNotificationsStartOnceTheSystemsSettingsAllowThem() = app.scenario {
        signIn("alice")
        push.allowed = PushPermission.Blocked
        comeToForeground()
        val settings = newAdvancedSettings()
        assertEquals(ReviewPushStatus.Blocked, settings.state.shown().reviewNotifications)

        settings.setReviewNotifications(true)
        assertEquals(ReviewPushStatus.Blocked, settings.state.shown().reviewNotifications)
        assertEquals(emptyList<Any>(), optIns())

        push.allowed = PushPermission.Allowed
        comeToForeground()
        assertEquals(ReviewPushStatus.On, settings.state.shown().reviewNotifications)
        assertEquals(mapOf("device-1" to "alice"), accountServer.pushDevices)
        assertEquals(listOf<Any>("android" to "granted"), optIns())
    }

    @Test
    fun turningThemOffTakesTheDeviceAway() = app.scenario {
        signIn("alice")
        turnOn()
        assertTrue(shows("alice"))

        newAdvancedSettings().setReviewNotifications(false)
        settle()

        assertEquals(emptyMap<String, String>(), accountServer.pushDevices)
        assertFalse(push.isRegistered)
        assertFalse(shows("alice"))
    }

    @Test
    fun turnedOffOfflineTheDeviceIsTakenAwayOnTheNextStart() = app.scenario {
        signIn("alice")
        turnOn()
        accountServer.unreachable = true
        push.unreachable = true
        newAdvancedSettings().setReviewNotifications(false)
        settle()
        assertEquals(mapOf("device-1" to "alice"), accountServer.pushDevices)
        assertFalse("what still arrives isn't shown", shows("alice"))

        accountServer.unreachable = false
        push.unreachable = false
        restart()
        assertEquals(emptyMap<String, String>(), accountServer.pushDevices)
    }

    @Test
    fun aFailedRegistrationIsTriedAgain() = app.scenario {
        signIn("alice")
        accountServer.unreachable = true
        turnOn()
        assertEquals(listOf<Any>("android" to "failed"), optIns())
        assertEquals(emptyMap<String, String>(), accountServer.pushDevices)

        accountServer.unreachable = false
        comeToForeground()
        assertEquals(mapOf("device-1" to "alice"), accountServer.pushDevices)
        assertEquals("only counted once", 1, optIns().size)
    }

    @Test
    fun signingOutTakesTheDeviceAwayAndSigningInGivesItToThatAccount() = app.scenario {
        signIn("alice")
        turnOn()

        newAccountScreen().signOut()
        settle()
        assertNull(account.signedInUid.value)
        assertEquals(emptyMap<String, String>(), accountServer.pushDevices)
        assertFalse(push.isRegistered)
        assertFalse(shows("alice"))

        signIn("bob")
        assertEquals(mapOf("device-1" to "bob"), accountServer.pushDevices)
        assertTrue(shows("bob"))
        assertFalse(shows("alice"))
        assertEquals("bob didn't opt in himself, so it isn't counted", 1, optIns().size)
    }

    @Test
    fun signingOutOfflineStillSignsOutAndTheAccountsAnswersArentShown() = app.scenario {
        signIn("alice")
        turnOn()
        accountServer.unreachable = true
        push.unreachable = true

        newAccountScreen().signOut()
        settle()
        assertNull(account.signedInUid.value)
        assertEquals("the server still has it", mapOf("device-1" to "alice"), accountServer.pushDevices)
        assertFalse(shows("alice"))

        accountServer.unreachable = false
        push.unreachable = false
        signIn("bob")
        assertEquals(mapOf("device-1" to "bob"), accountServer.pushDevices)
        assertFalse(shows("alice"))
    }

    @Test
    fun aServerThatDoesntAnswerHoldsSigningOutUpOnlyBriefly() = app.scenario {
        signIn("alice")
        turnOn()
        accountServer.pushCallDelayMs = 60_000

        newAccountScreen().signOut()
        settleFor(2_900)
        assertEquals("alice", account.signedInUid.value)
        settleFor(200)
        assertNull(account.signedInUid.value)
    }

    @Test
    fun theDeviceIsRegisteredAgainOnEachStartWithItsIdNow() = app.scenario {
        signIn("alice")
        turnOn()

        restart(whileClosed = {
            accountServer.pushDevices.clear()
            push.installationId = "device-2"
        })
        assertEquals(mapOf("device-2" to "alice"), accountServer.pushDevices)

        // and signing out takes away the new one
        newAccountScreen().signOut()
        settle()
        assertEquals(emptyMap<String, String>(), accountServer.pushDevices)
    }

    @Test
    fun anIdThatChangesWhileTheAppRunsReplacesTheOld() = app.scenario {
        signIn("alice")
        turnOn()
        TestScope(dispatcher).async { reviewNotifications.onDeviceRegistered("device-2") }
        settle()
        assertEquals("alice", accountServer.pushDevices["device-2"])
    }

    @Test
    fun nothingIsRegisteredWithoutOptingIn() = app.scenario {
        push.allowed = PushPermission.Allowed
        signIn("alice")
        restart()
        TestScope(dispatcher).async { reviewNotifications.onDeviceRegistered("device-1") }
        settle()
        assertEquals(emptyMap<String, String>(), accountServer.pushDevices)
        assertFalse(push.isRegistered)
    }

    @Test
    fun reviewEmailsAreOnUntilTurnedOff() = app.scenario {
        signIn("alice")
        val settings = newAdvancedSettings()
        assertEquals(true, settings.state.shown().reviewEmails)

        settings.setReviewEmails(false)
        assertEquals(false, settings.state.shown().reviewEmails)
        assertEquals(setOf("alice"), accountServer.withoutReviewEmails)
        assertEquals(false, newAdvancedSettings().state.shown().reviewEmails)

        // the choice is each account's own
        signIn("bob")
        assertEquals(true, newAdvancedSettings().state.shown().reviewEmails)
    }

    @Test
    fun aReviewEmailsChangeThatFailsGoesBackAndSaysSo() = app.scenario {
        signIn("alice")
        val settings = newAdvancedSettings()
        settings.state.shown()
        accountServer.unreachable = true

        settings.setReviewEmails(false)
        assertEquals(true, settings.state.shown().reviewEmails)
        assertTrue(settings.state.shown().reviewEmailsFailed)
    }

    @Test
    fun reviewEmailsCantBeChangedWhileTheyArentKnown() = app.scenario {
        signIn("alice")
        backend.failure = FakeTabsBackend.Failure.Offline
        val settings = newAdvancedSettings().state.shown()
        assertTrue(settings.showReviewEmails)
        assertNull(settings.reviewEmails)
    }

    @Test
    fun signedOutThereAreNoReviewSettings() = app.scenario {
        val settings = newAdvancedSettings().state.shown()
        assertNull(settings.reviewNotifications)
        assertFalse(settings.showReviewEmails)
    }
}

/** The foss edition, which has no accounts, so nothing to be told about */
@RunWith(RobolectricTestRunner::class)
class FossReviewNotificationsTest {
    /** The app, in its foss edition */
    @get:Rule
    val app = TestApp(Edition.FOSS)

    @Test
    fun thereAreNoReviewSettings() = app.scenario {
        val settings = newAdvancedSettings().state.shown()
        assertNull(settings.reviewNotifications)
        assertFalse(settings.showReviewEmails)
    }
}
