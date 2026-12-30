package com.gbros.tabslite.scenarios

import com.gbros.tabslite.ui.common.Message
import com.gbros.tabslite.testing.TestApp
import com.gbros.tabslite.ui.home.PlaylistsItem
import com.gbros.tabslite.utilities.UserFeedback
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

/** Sending feedback and problem reports from several screens, and the tags sent with them. */
@RunWith(RobolectricTestRunner::class)
class FeedbackTest {
    /** The freshly installed app this test runs on. */
    @get:Rule
    val app = TestApp()

    @Test
    fun feedbackFromTheMenuIsSentAndThanked() = app.scenario {
        val home = newHome()

        home.sendFeedback("Please add a metronome", email = "reply@example.com")

        assertEquals(Message.FeedbackSent, home.state.shown().userMessage?.message)
        assertEquals(
            listOf(UserFeedback("Please add a metronome", "reply@example.com", mapOf("signed_in" to "false", "pro" to "false"))),
            sentFeedback,
        )
    }

    @Test
    fun feedbackThatCouldntBeSentSaysSo() = app.scenario {
        feedbackFails = true
        val home = newHome()

        home.sendFeedback("Please add a metronome")

        assertEquals(Message.FeedbackFailed, home.state.shown().userMessage?.message)
        assertEquals(emptyList<UserFeedback>(), sentFeedback)
    }

    @Test
    fun aProblemReportThatCouldntBeSentSaysSo() = app.scenario {
        val wonderwall = backend.addTab(songName = "Wonderwall", artistName = "Oasis")
        feedbackFails = true
        val tabScreen = newTabScreen(wonderwall.tabId)

        tabScreen.reportProblem("The chords are a line too low")

        assertEquals(Message.FeedbackFailed, tabScreen.state.shown().userMessage?.message)
    }

    @Test
    fun feedbackSaysWhetherTheUserIsSignedInAndHasPro() = app.scenario {
        signIn("free-user")
        newHome().sendFeedback("Free")
        signInWithPro("pro-user")
        newHome().sendFeedback("Pro")
        settle()

        assertEquals(listOf("true" to "false", "true" to "true"), sentFeedback.map { it.tags["signed_in"] to it.tags["pro"] })
    }

    @Test
    fun aProblemReportedOnATabSaysWhichTab() = app.scenario {
        val wonderwall = backend.addTab(songName = "Wonderwall", artistName = "Oasis")
        signInWithPro("pro-user")
        val tabScreen = newTabScreen(wonderwall.tabId)

        tabScreen.reportProblem("The chords are a line too low")

        assertEquals(Message.FeedbackSent, tabScreen.state.shown().userMessage?.message)
        assertEquals(mapOf("signed_in" to "true", "pro" to "true", "tab_id" to wonderwall.tabId), sentFeedback.single().tags)
        assertNull(sentFeedback.single().email)
    }

    @Test
    fun feedbackFormsStartWithTheSignedInEmailAndProStatus() = app.scenario {
        signInWithPro("pro-user")

        assertEquals("pro-user@example.com", newHome().state.shown().accountEmail)
        assertEquals(true, newHome().state.shown().isPlus)
        assertEquals("pro-user@example.com", newCreateTab().state.shown().accountEmail)
    }

    @Test
    fun feedbackFromTheTabEditorIsSentAndThanked() = app.scenario {
        signIn("free-user")
        val create = newCreateTab()

        create.sendFeedback("The chord buttons are small", null, screenshot = null)
        settle()

        assertEquals(Message.FeedbackSent, create.state.shown().userMessage?.message)
        assertEquals(mapOf("signed_in" to "true", "pro" to "false", "screen" to "create_tab"), sentFeedback.single().tags)
    }

    @Test
    fun feedbackFromAPlaylistsMenuIsSentAndThanked() = app.scenario {
        newHome().createPlaylist("Gig")
        val playlist = newPlaylistScreen(newHome().state.shown().playlists.single().playlistId)

        playlist.sendFeedback("Let me reorder faster")

        assertEquals(Message.FeedbackSent, playlist.state.shown().userMessage?.message)
        assertEquals("Let me reorder faster", sentFeedback.single().message)
    }

    @Test
    fun feedbackFromASavedSearchsMenuIsSentAndThanked() = app.scenario {
        signInWithPro("pro-user")
        val search = newSavedSearch(newHome().state.shown().playlistItems.filterIsInstance<PlaylistsItem.OfSearch>().first().details.id)
        assertEquals("pro-user@example.com", search.state.shown().accountEmail)
        assertTrue(search.state.shown().isPlus)

        search.sendFeedback("Let me sort these")

        assertEquals(Message.FeedbackSent, search.state.shown().userMessage?.message)
        assertEquals("Let me sort these", sentFeedback.single().message)
    }

    @Test
    fun feedbackFromTheTunerIsSentAndThanked() = app.scenario {
        signInWithPro("pro-user")
        val tuner = newTuner()
        assertEquals("pro-user@example.com", tuner.state.shown().accountEmail)

        tuner.sendFeedback("Let me favorite tunings")

        assertEquals(Message.FeedbackSent, tuner.state.shown().userMessage?.message)
        assertEquals("Let me favorite tunings", sentFeedback.single().message)
    }

    @Test
    fun writingToPrioritySupportFromTheAccountScreenIsSentAndThanked() = app.scenario {
        signInWithPro("pro-user")
        val account = newAccountScreen()

        account.sendFeedback("My playlists don't sync")

        assertEquals(Message.FeedbackSent, account.state.shown().userMessage?.message)
        assertEquals("My playlists don't sync", sentFeedback.single().message)
        assertEquals("true", sentFeedback.single().tags["pro"])
    }

    @Test
    fun emptyFeedbackIsntSent() = app.scenario {
        val home = newHome()

        home.sendFeedback("   ")

        assertNull(home.state.shown().userMessage)
        assertEquals(emptyList<UserFeedback>(), sentFeedback)
    }
}
