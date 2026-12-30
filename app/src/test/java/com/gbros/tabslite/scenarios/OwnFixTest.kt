package com.gbros.tabslite.scenarios

import com.gbros.tabslite.LoadingState
import com.gbros.tabslite.data.tab.ReviewOutcome
import com.gbros.tabslite.data.tab.Tab
import com.gbros.tabslite.testing.FakeTabsBackend
import com.gbros.tabslite.testing.TestApp
import com.gbros.tabslite.testing.TestCreateTabScreen
import com.gbros.tabslite.ui.tab.OwnFixStatus
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

/** A fix the user suggests to somebody's tab: keeping it while they sign in, and showing it to them on the tab */
@RunWith(RobolectricTestRunner::class)
class OwnFixTest {
    /** The app, in its full edition */
    @get:Rule
    val app = TestApp()

    /** The approved tab everyone sees */
    private fun TestApp.wonderwall(): Tab = backend.addTab("Wonderwall", content = PUBLISHED, difficulty = "novice")

    /** Submits what's written and expects it to be sent */
    private fun TestCreateTabScreen.submitSuccessfully() {
        submitTab()
        assertEquals(LoadingState.Success, with(app) { state.shown() }.submissionStatus)
    }

    /** Suggests the fix [content] to [tab] as the signed in user */
    private fun TestApp.suggest(tab: Tab, content: String) {
        val editor = newSuggestFix(tab.songId, tab.tabId)
        editor.typeContent(content)
        editor.submitSuccessfully()
    }

    @Test
    fun aFixWrittenSignedOutIsStillThereIfTheAppIsClosedWhileSigningIn() = app.scenario {
        val tab = wonderwall()
        val editor = newSuggestFix(tab.songId, tab.tabId)
        editor.typeContent(FIXED)
        editor.summaryUpdated("Fixed a typo")

        editor.keepDraftForSignIn()
        settle()
        assertFalse("the editor stays open under the account screen", editor.state.shown().draftSaved)

        // swiped away, so nothing is left of the screen's own saved state
        signIn("alice")
        val reopened = newSuggestFix(tab.songId, tab.tabId)
        assertEquals(FIXED, reopened.state.shown().content)
        assertEquals("Fixed a typo", reopened.summary)
        reopened.submitSuccessfully()

        assertEquals(FIXED, backend.editsOf(tab.tabId)["alice"]?.content)
        // sent, so the draft isn't offered again
        assertFalse(newSuggestFix(tab.songId, tab.tabId).state.shown().isSavedDraft)
    }

    @Test
    fun aFixIsSubmittedFromTheSameScreenAfterSigningIn() = app.scenario {
        val tab = wonderwall()
        val editor = newSuggestFix(tab.songId, tab.tabId)
        editor.typeContent(FIXED)
        editor.keepDraftForSignIn()

        signIn("alice")
        assertEquals(FIXED, editor.state.shown().content)
        assertTrue(editor.state.shown().canSubmit)
        editor.submitSuccessfully()

        assertEquals(FIXED, backend.editsOf(tab.tabId)["alice"]?.content)
        assertFalse(newSuggestFix(tab.songId, tab.tabId).state.shown().isSavedDraft)
    }

    @Test
    fun aFixThatFailsToSendAfterSigningInKeepsItsDraft() = app.scenario {
        val tab = wonderwall()
        val editor = newSuggestFix(tab.songId, tab.tabId)
        editor.typeContent(FIXED)
        editor.keepDraftForSignIn()
        signIn("alice")
        editor.state.shown()

        backend.failure = FakeTabsBackend.Failure.Unexpected
        editor.submitTab()
        assertTrue(editor.state.shown().submissionStatus is LoadingState.Error)
        backend.failure = null

        assertEquals(FIXED, newSuggestFix(tab.songId, tab.tabId).state.shown().content)
    }

    @Test
    fun leavingToSignInWithNothingWrittenSavesNoDraft() = app.scenario {
        val tab = wonderwall()
        val editor = newSuggestFix(tab.songId, tab.tabId)
        editor.state.shown()

        editor.keepDraftForSignIn()

        assertFalse(newSuggestFix(tab.songId, tab.tabId).state.shown().isSavedDraft)
    }

    @Test
    fun aFixWrittenSignedOutDoesNotSilentlyReplaceTheAccountsEarlierOne() = app.scenario {
        val tab = wonderwall()
        signIn("alice")
        suggest(tab, "[Verse]\nEarlier fix")
        signIn(null)

        val editor = newSuggestFix(tab.songId, tab.tabId)
        editor.typeContent(FIXED)
        assertFalse(editor.state.shown().replacesEarlierFix)
        signIn("alice")

        assertTrue(editor.state.shown().replacesEarlierFix)
        assertEquals("[Verse]\nEarlier fix", backend.editsOf(tab.tabId)["alice"]?.content)
        editor.submitSuccessfully()
        assertEquals(FIXED, backend.editsOf(tab.tabId)["alice"]?.content)
    }

    @Test
    fun submittingBeforeTheEarlierFixWasFoundAsksAgain() = app.scenario {
        val tab = wonderwall()
        signIn("alice")
        suggest(tab, "[Verse]\nEarlier fix")
        signIn(null)
        val editor = newSuggestFix(tab.songId, tab.tabId)
        editor.typeContent(FIXED)
        editor.state.shown()

        // it couldn't be looked up when the user signed in
        backend.failure = FakeTabsBackend.Failure.Offline
        signIn("alice")
        backend.failure = null
        editor.submitTab()

        assertEquals(LoadingState.NotStarted, editor.state.shown().submissionStatus)
        assertTrue(editor.state.shown().replacesEarlierFix)
        assertEquals("[Verse]\nEarlier fix", backend.editsOf(tab.tabId)["alice"]?.content)
        editor.submitSuccessfully()
        assertEquals(FIXED, backend.editsOf(tab.tabId)["alice"]?.content)
    }

    @Test
    fun aPendingFixShowsOnTheTabToItsAuthorOnly() = app.scenario {
        val tab = wonderwall()
        signIn("alice")
        val open = newTabScreen(tab.tabId)
        assertNull(open.state.shown().ownFix)
        suggest(tab, FIXED)

        assertEquals(FIXED, open.state.shown().tab?.content)
        assertEquals(OwnFixStatus.Pending, open.state.shown().ownFix)
        disconnect()
        assertEquals(FIXED, newTabScreen(tab.tabId).state.shown().tab?.content)
        reconnect()

        signIn("bob")
        assertEquals(PUBLISHED, open.state.shown().tab?.content)
        assertNull(open.state.shown().ownFix)
        signIn(null)
        assertEquals(PUBLISHED, newTabScreen(tab.tabId).state.shown().tab?.content)
        assertEquals(PUBLISHED, backend.tab(tab.tabId)?.content)
    }

    @Test
    fun aFixSuggestedOnAnotherDeviceShowsToo() = app.scenario {
        val tab = wonderwall()
        signIn("alice")
        backend.suggestElsewhere(tab.tabId, uid = "alice", content = FIXED)

        val shown = newTabScreen(tab.tabId).state.shown()

        assertEquals(FIXED, shown.tab?.content)
        assertEquals(OwnFixStatus.Pending, shown.ownFix)
    }

    @Test
    fun aFixStillOnItsWayShows() = app.scenario {
        val tab = wonderwall()
        signIn("alice")
        val editor = newSuggestFix(tab.songId, tab.tabId)
        editor.typeContent(FIXED)
        editor.state.shown()

        backend.failure = FakeTabsBackend.Failure.Late
        editor.submitTab()
        editor.state.shown()

        assertEquals(FIXED, newTabScreen(tab.tabId).state.shown().tab?.content)
        backend.failure = null
        settle()
        assertEquals(FIXED, backend.editsOf(tab.tabId)["alice"]?.content)
    }

    @Test
    fun aDeclinedFixStaysOnTheTabForItsAuthorUntilTheyDiscardIt() = app.scenario {
        val tab = wonderwall()
        signIn("alice")
        suggest(tab, FIXED)
        backend.answerFix(tab.tabId, uid = "alice", declinedFor = "Please say why.")

        // found out by opening the tab, before the answers are next fetched
        val screen = newTabScreen(tab.tabId)
        val shown = screen.state.shown()
        assertEquals(FIXED, shown.tab?.content)
        assertEquals(OwnFixStatus.Declined, shown.ownFix)
        assertEquals(ReviewOutcome.FixDeclined, shown.reviewCard?.outcome)
        assertEquals("Please say why.", shown.reviewCard?.reason)
        screen.onReviewCardShown()
        assertEquals(FIXED, newTabScreen(tab.tabId).state.shown().tab?.content)

        screen.onDiscardDeclinedFix()
        assertEquals(PUBLISHED, screen.state.shown().tab?.content)
        assertNull(screen.state.shown().ownFix)
    }

    @Test
    fun aDeclinedFixThatBecomesANewVersionLeavesTheTab() = app.scenario {
        val tab = wonderwall()
        signIn("alice")
        suggest(tab, FIXED)
        backend.answerFix(tab.tabId, uid = "alice", declinedFor = "Please submit this as a new version.")
        assertEquals(FIXED, newTabScreen(tab.tabId).state.shown().tab?.content)

        val fix = newSuggestFix(tab.songId, tab.tabId)
        assertEquals("Please submit this as a new version.", fix.state.shown().declinedReason)
        fix.makeNewVersion()
        val draft = fix.state.shown().newVersionOf?.draft

        val version = newCreateTab(tab.songId, startingTabId = tab.tabId, draft = draft).state.shown()
        assertEquals(FIXED, version.content)
        assertFalse(version.keepPrivate)
        assertNull(version.declinedReason)
        val original = newTabScreen(tab.tabId).state.shown()
        assertEquals(PUBLISHED, original.tab?.content)
        assertNull(original.reviewCard)
    }

    @Test
    fun anApprovedFixIsTheTabForEveryone() = app.scenario {
        val tab = wonderwall()
        signIn("alice")
        suggest(tab, FIXED)
        backend.answerFix(tab.tabId, uid = "alice")

        val screen = newTabScreen(tab.tabId)
        screen.onReviewCardShown()
        assertEquals(FIXED, screen.state.shown().tab?.content)
        assertNull(screen.state.shown().ownFix)

        signIn(null)
        assertEquals(FIXED, newTabScreen(tab.tabId).state.shown().tab?.content)
    }

    companion object {
        /** The tab as it was approved */
        private const val PUBLISHED = "[Verse]\nWrong words"

        /** The tab with the user's fix */
        private const val FIXED = "[Verse]\nRight words"
    }
}
