package com.gbros.tabslite.scenarios

import com.gbros.tabslite.Edition
import com.gbros.tabslite.LoadingState
import com.gbros.tabslite.data.tab.ReviewOutcome
import com.gbros.tabslite.data.tab.Tab
import com.gbros.tabslite.testing.FakeTabsBackend
import com.gbros.tabslite.testing.TestApp
import com.gbros.tabslite.testing.TestCreateTabScreen
import com.gbros.tabslite.ui.tab.OwnFixStatus
import com.gbros.tabslite.ui.tab.ReviewCardUiState
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

/** What the user sees once moderators have reviewed their tab or suggested fix, and trying again when it was declined */
@RunWith(RobolectricTestRunner::class)
class ReviewResponsesTest {
    /** The app, in its full edition */
    @get:Rule
    val app = TestApp()

    /** Alice's tab waiting for review, stored on this device and in her Favorites, with alice signed in */
    private fun TestApp.alicesPendingTab(songName: String = "Wonderwall"): Tab {
        signIn("alice")
        val tab = backend.addTab(songName, status = Tab.STATUS_PENDING, author = "alice")
        newTabScreen(tab.tabId).onFavoriteButtonClick()
        settle()
        return tab
    }

    /** An approved tab by nobody that alice, signed in, suggested the fix [content] to */
    private fun TestApp.tabAliceFixed(content: String = "[Verse]\nFixed words"): Tab {
        signIn("alice")
        val tab = backend.addTab("Wonderwall", content = "[Verse]\nWrong words")
        newSuggestFix(tab.songId, tab.tabId).submit(content)
        return tab
    }

    /** Writes [content] and submits it */
    private fun TestCreateTabScreen.submit(content: String) {
        typeContent(content)
        app.settle()
        submitTab()
        app.settle()
        assertEquals(LoadingState.Success, state.value.submissionStatus)
    }

    /** Moderators' answers arrive: the user comes back to the app the next day */
    private fun TestApp.nextDay() {
        passHours(24)
        bringToForeground()
    }

    @Test
    fun aDeclinedTabSaysWhyAndIsSubmittedAgain() = app.scenario {
        val tab = alicesPendingTab()
        val home = newHome()
        assertEquals(emptyList<Any>(), home.state.shown().newResponses)

        backend.answerTab(tab.tabId, declinedFor = "Please remove the credit.")
        nextDay()

        // the menu and the list say there's an answer, and the list no longer says it's under review
        val shown = home.state.shown()
        assertEquals(listOf(tab.tabId), shown.newResponses.map { it.tabId })
        assertEquals(setOf(tab.tabId), shown.newResponseTabIds)
        assertEquals(Tab.STATUS_REJECTED, shown.favorites.songs.single().tab.status)

        val screen = newTabScreen(tab.tabId)
        assertEquals(ReviewCardUiState(ReviewOutcome.TabDeclined, "Please remove the credit."), screen.state.shown().reviewCard)
        screen.onReviewCardShown()

        // seen, so nothing points to it any more, but the tab still says why
        assertEquals(emptyList<Any>(), home.state.shown().newResponses)
        assertEquals("Please remove the credit.", newTabScreen(tab.tabId).state.shown().reviewCard?.reason)
        assertEquals(true, backend.responseTo("alice", tab.tabId)?.isRead)

        val editor = newEditOwnTab(tab.songId, tab.tabId)
        assertEquals("Please remove the credit.", editor.state.shown().declinedReason)
        assertTrue(editor.state.shown().isResubmission)
        editor.submit("[Verse]\nWithout the credit")

        assertEquals(Tab.STATUS_PENDING, backend.tab(tab.tabId)?.status)
        assertEquals("[Verse]\nWithout the credit", backend.tab(tab.tabId)?.content)
        val resubmitted = screen.state.shown()
        assertEquals(Tab.STATUS_PENDING, resubmitted.tab?.status)
        assertNull(resubmitted.reviewCard)
    }

    @Test
    fun aDeclinedTabCanBeKeptPrivate() = app.scenario {
        val tab = alicesPendingTab()
        backend.answerTab(tab.tabId, declinedFor = "Not a song.")
        nextDay()

        val screen = newTabScreen(tab.tabId)
        screen.onReviewCardShown()
        screen.onCancelReview()
        settle()

        assertEquals(Tab.STATUS_PRIVATE, backend.tab(tab.tabId)?.status)
        assertEquals(Tab.STATUS_PRIVATE, screen.state.shown().tab?.status)
        assertNull(screen.state.shown().reviewCard)
        assertNull(backend.responseTo("alice", tab.tabId))
    }

    @Test
    fun anApprovedTabSaysSoOnce() = app.scenario {
        val tab = alicesPendingTab()
        backend.answerTab(tab.tabId)
        nextDay()
        assertEquals(1, newHome().state.shown().newResponses.size)

        val screen = newTabScreen(tab.tabId)
        screen.onReviewCardShown()

        assertEquals(ReviewCardUiState(ReviewOutcome.TabApproved), screen.state.shown().reviewCard)
        assertEquals(emptyList<Any>(), newHome().state.shown().newResponses)
        assertNull(backend.responseTo("alice", tab.tabId))
        assertNull(newTabScreen(tab.tabId).state.shown().reviewCard)

        screen.onDismissReviewCard()
        assertNull(screen.state.shown().reviewCard)
    }

    @Test
    fun aDeclinedFixIsKeptToChangeAndSubmitAgain() = app.scenario {
        val tab = tabAliceFixed()
        backend.answerFix(tab.tabId, uid = "alice", declinedFor = "Please say why.")
        nextDay()

        // a tab in none of the user's lists: the menu still leads to it
        assertEquals(listOf(tab.tabId), newHome().state.shown().newResponses.map { it.tabId })
        val screen = newTabScreen(tab.tabId)
        assertEquals(ReviewCardUiState(ReviewOutcome.FixDeclined, "Please say why."), screen.state.shown().reviewCard)
        screen.onReviewCardShown()

        val editor = newSuggestFix(tab.songId, tab.tabId)
        assertEquals("[Verse]\nFixed words", editor.state.shown().content)
        assertEquals("Please say why.", editor.state.shown().declinedReason)
        assertFalse(editor.state.shown().hasPendingFix)
        editor.submit("[Verse]\nBetter words")

        assertEquals("[Verse]\nBetter words", backend.editsOf(tab.tabId).getValue("alice").content)
        assertNull(screen.state.shown().reviewCard)
        val again = newSuggestFix(tab.songId, tab.tabId).state.shown()
        assertTrue(again.hasPendingFix)
        assertNull(again.declinedReason)

        backend.answerFix(tab.tabId, uid = "alice")
        nextDay()
        val approved = newTabScreen(tab.tabId).state.shown()
        assertEquals(ReviewCardUiState(ReviewOutcome.FixApproved), approved.reviewCard)
        assertEquals("[Verse]\nBetter words", approved.tab?.content)
    }

    @Test
    fun aFixAPersonHasToDecideAboutIsSaidToTakeLonger() = app.scenario {
        val tab = tabAliceFixed()
        val screen = newTabScreen(tab.tabId)
        assertFalse(screen.state.shown().isReviewSlow)

        backend.escalate(tab.tabId, uid = "alice")
        nextDay()

        val shown = screen.state.shown()
        assertTrue(shown.isReviewSlow)
        // it still waits: the tab has the fix, and nothing was answered
        assertEquals(OwnFixStatus.Pending, shown.ownFix)
        assertEquals("[Verse]\nFixed words", shown.tab?.content)
        assertNull(shown.reviewCard)
        assertEquals(emptyList<Any>(), newHome().state.shown().newResponses)
        assertEquals(emptyList<Any>(), newReviewResponses().responses)
        val editor = newSuggestFix(tab.songId, tab.tabId)
        assertTrue(editor.state.shown().hasPendingFix)
        assertNull(editor.state.shown().declinedReason)

        // changed, it's reviewed from the start
        editor.submit("[Verse]\nBetter words")
        assertFalse(screen.state.shown().isReviewSlow)

        backend.escalate(tab.tabId, uid = "alice")
        nextDay()
        assertTrue(screen.state.shown().isReviewSlow)
        backend.answerFix(tab.tabId, uid = "alice")
        nextDay()
        assertFalse(screen.state.shown().isReviewSlow)
        assertEquals(ReviewOutcome.FixApproved, screen.state.shown().reviewCard?.outcome)
    }

    @Test
    fun aTabAPersonHasToDecideAboutIsSaidToTakeLonger() = app.scenario {
        val tab = alicesPendingTab()
        backend.escalate(tab.tabId, uid = "alice")
        nextDay()

        val screen = newTabScreen(tab.tabId)
        assertTrue(screen.state.shown().isReviewSlow)
        assertNull(screen.state.shown().reviewCard)
        assertEquals(emptyList<Any>(), newHome().state.shown().newResponses)

        // changed while it waits, it's reviewed from the start
        newEditOwnTab(tab.songId, tab.tabId).submit("[Verse]\nBetter words")
        assertFalse(screen.state.shown().isReviewSlow)
        assertNull(backend.responseTo("alice", tab.tabId))

        backend.escalate(tab.tabId, uid = "alice")
        nextDay()
        assertTrue(screen.state.shown().isReviewSlow)
        screen.onCancelReview()
        settle()
        assertFalse(screen.state.shown().isReviewSlow)
    }

    @Test
    fun aDeclinedFixCanBeDiscarded() = app.scenario {
        val tab = tabAliceFixed()
        backend.answerFix(tab.tabId, uid = "alice", declinedFor = "Please say why.")
        nextDay()

        val screen = newTabScreen(tab.tabId)
        screen.onDiscardDeclinedFix()

        assertNull(screen.state.shown().reviewCard)
        assertNull(backend.responseTo("alice", tab.tabId))
        assertEquals("[Verse]\nWrong words", newSuggestFix(tab.songId, tab.tabId).state.shown().content)
    }

    @Test
    fun severalAnswersAreListedLatestFirst() = app.scenario {
        val first = alicesPendingTab("Wonderwall")
        val second = alicesPendingTab("Yesterday")
        backend.answerTab(first.tabId, declinedFor = "Please remove the credit.")
        backend.answerTab(second.tabId)
        nextDay()

        assertEquals(2, newHome().state.shown().newResponses.size)
        assertEquals(listOf("Yesterday", "Wonderwall"), newReviewResponses().responses.map { it.songName })

        newTabScreen(first.tabId).onReviewCardShown()
        newTabScreen(second.tabId).onReviewCardShown()

        // the declined one is still there to act on
        assertEquals(listOf(true), newReviewResponses().responses.map { it.isRead })
        assertEquals(emptyList<Any>(), newHome().state.shown().newResponses)
    }

    @Test
    fun theVersionMenuMarksAVersionWithANewAnswer() = app.scenario {
        val tab = tabAliceFixed()
        backend.answerFix(tab.tabId, uid = "alice")
        nextDay()
        val other = backend.addTab("Wonderwall", version = 2)

        val screen = newTabScreen(other.tabId)
        assertEquals(true, screen.state.shown().versionMarks[tab.tabId]?.hasNewResponse)

        newTabScreen(tab.tabId).onReviewCardShown()
        settle()
        assertFalse(screen.state.shown().versionMarks[tab.tabId]?.hasNewResponse ?: false)
    }

    @Test
    fun answersAreOnlyShownToTheirAccount() = app.scenario {
        val tab = alicesPendingTab()
        backend.answerTab(tab.tabId, declinedFor = "Please remove the credit.")
        nextDay()
        val home = newHome()
        assertEquals(1, home.state.shown().newResponses.size)

        signIn(null)
        assertEquals(emptyList<Any>(), home.state.shown().newResponses)
        signIn("bob")
        assertEquals(emptyList<Any>(), home.state.shown().newResponses)
        signIn("alice")
        assertEquals(1, home.state.shown().newResponses.size)
    }

    @Test
    fun answersAreFetchedAtMostHourlyAndTriedAgainAfterFailing() = app.scenario {
        val tab = alicesPendingTab()
        backend.answerTab(tab.tabId)
        bringToForeground()
        assertEquals(emptyList<Any>(), newHome().state.shown().newResponses)

        passHours(2)
        backend.failure = FakeTabsBackend.Failure.Offline
        bringToForeground()
        backend.failure = null
        bringToForeground()

        assertEquals(1, newHome().state.shown().newResponses.size)
    }

    @Test
    fun aTabDeletedOnAnotherDeviceIsOnlyHere() = app.scenario {
        val tab = alicesPendingTab()

        backend.takeDown(tab.tabId)  // which this server then has no trace of
        val shown = newTabScreen(tab.tabId).state.shown()

        assertEquals(Tab.STATUS_GONE, shown.tab?.status)
        assertFalse(shown.canEditOwn)
        assertNull(shown.reviewCard)
        assertTrue(shown.content.isNotEmpty())
    }
}

/** The edition without accounts, which nobody can submit from */
@RunWith(RobolectricTestRunner::class)
class ReviewResponsesWithoutAccountsTest {
    /** The app, in its foss edition */
    @get:Rule
    val app = TestApp(edition = Edition.FOSS)

    @Test
    fun nothingIsShownOrAsked() = app.scenario {
        passHours(24)
        bringToForeground()

        assertEquals(emptyList<Any>(), newHome().state.shown().newResponses)
    }
}
