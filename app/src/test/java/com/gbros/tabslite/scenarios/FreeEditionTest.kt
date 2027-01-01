package com.gbros.tabslite.scenarios

import com.gbros.tabslite.Edition
import com.gbros.tabslite.data.tuner.TunerInstrument
import com.gbros.tabslite.testing.TestApp
import com.gbros.tabslite.ui.playlist.SharedPlaylistUiState
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

/**
 * The free edition (iOS), which has accounts and what they give for free, but no Pro: it's hidden (not
 * locked), and a subscriber's Pro does nothing but show a note on the account screen.
 */
@RunWith(RobolectricTestRunner::class)
class FreeEditionTest {
    /** The freshly installed free edition this test runs on. */
    @get:Rule
    val app = TestApp(Edition.FREE)

    @Test
    fun theHomeMenuHasTheAccountAndCreatesTabsInTheApp() = app.scenario {
        val home = newHome().state.shown()

        assertTrue(home.showAccount)
        assertFalse(home.proAvailable)
        assertTrue(home.showImportTab)
        assertNull(home.createTabOnWebUrl)
        assertFalse(home.sendsFeedbackByEmail)
    }

    @Test
    fun tabsAreRatedAndEditedInTheApp() = app.scenario {
        val tab = backend.addTab("Wonderwall", "Oasis")
        signIn("alice")

        val state = newTabScreen(tab.tabId).state.shown()

        assertTrue(state.showRating)
        assertTrue(state.canRate)
        assertNull(state.newVersionOnWebUrl)
        assertNull(state.suggestFixOnWebUrl)
    }

    @Test
    fun sponsoredProDoesNothingAndIsntMentioned() = app.scenario {
        accountServer.grantPro("alice", expiresAtMs = nowMs - 1000)
        accountServer.sponsorPro("s1", nowMs + 1_000_000_000)
        accountServer.approveSponsor("s1", "Sam")
        signIn("alice")

        val account = newAccountScreen().state.shown()
        assertFalse(account.isPlus)
        assertFalse(account.hasUnavailablePro)
        assertNull(account.proSponsoredUntil)
        assertFalse(account.canSponsorPro)
        assertNull(sponsorships.notice.value)
    }

    @Test
    fun proSponsoredForTheAccountDoesNothingButShowANote() = app.scenario {
        accountServer.sponsorAccount("alice", "a1", nowMs + 1_000_000_000)
        signIn("alice")

        val account = newAccountScreen().state.shown()
        assertFalse(account.isPlus)
        assertTrue(account.hasUnavailablePro)
        assertNull(account.proSponsoredUntil)
        assertNull(sponsorships.notice.value)
    }

    @Test
    fun aSubscribersProDoesNothingButShowANote() = app.scenario {
        val tab = backend.addTab("Wonderwall", "Oasis")
        signInWithPro("alice")

        val account = newAccountScreen().state.shown()
        assertTrue(account.isSignedIn)
        assertFalse(account.proAvailable)
        assertFalse(account.isPlus)
        assertTrue(account.hasUnavailablePro)
        assertNull(account.plusPrice)

        assertFalse(newHome().state.shown().isPlus)
        val chords = newTabScreen(tab.tabId).state.shown().chords
        assertFalse(chords.isPlus)
        assertTrue(chords.instrumentOptions.none { it.isPlus })
        assertTrue(chords.tuningOptions.none { it.isPlus })
        assertFalse(chords.simplify.showCustomize)
        assertFalse(newTuner().state.shown().showA4)
        val picker = newTuningPicker(TunerInstrument.Guitar).state.shown()
        assertFalse(picker.shows(TunerInstrument.Guitar7))
        assertFalse(picker.showCustomTunings)
    }

    @Test
    fun aSubscribersPlaylistsArentSynced() = app.scenario {
        signInWithPro("alice")
        newHome().createPlaylist("Gig")
        val playlist = newHome().state.shown().playlists.single { it.title == "Gig" }

        assertFalse(remotePlaylists.isLive(playlist.syncId))
        assertFalse(newPlaylistScreen(playlist.playlistId).state.shown().canShare)
    }

    @Test
    fun aPrivateTabOffersShareOnlyWhileItsDialogHasSomethingToShow() = app.scenario {
        val shared = backend.addPrivateTab(songName = "Secret Song", author = "alice", readers = listOf("alice", "bob"))
        val unshared = backend.addPrivateTab(songName = "Another Secret", author = "alice")
        signInWithPro("alice")
        assertTrue(newTabScreen(shared.tabId).state.shown().offersPrivateSharing)
        assertTrue(newTabShareDialog(shared.tabId).state.shown().showsPeople)
        assertFalse(newTabScreen(unshared.tabId).state.shown().offersPrivateSharing)

        accountServer.endPro("alice")
        settle()
        assertFalse(newTabScreen(shared.tabId).state.shown().offersPrivateSharing)

        // someone it's shared with can leave it, whether or not they have Pro
        accountServer.grantPro("alice")
        signIn("bob")
        assertTrue(newTabScreen(shared.tabId).state.shown().offersPrivateSharing)
        assertTrue(newTabShareDialog(shared.tabId).state.shown().showsLeave)
    }

    @Test
    fun theNoteIsOnlyForAccountsWithPro() = app.scenario {
        signInWithPro("alice")
        val account = newAccountScreen()
        assertTrue(account.state.shown().hasUnavailablePro)

        signIn("bob")

        assertFalse(account.state.shown().hasUnavailablePro)
    }

    @Test
    fun smartScrollIsOfferedWithoutTheProSettings() = app.scenario {
        val settings = newAdvancedSettings().state.shown()

        assertTrue(settings.showSmartScroll)
        assertFalse(settings.showProSettings)
    }

    @Test
    fun aPlaylistSharedWithALinkOpensWithoutMentioningPro() = app.scenario {
        val tab = backend.addTab("Wonderwall", "Oasis")
        val shareId = remotePlaylists.shareFromAnotherAccount("bob", "Bob's gig", mapOf(tab.tabId to ("Wonderwall" to "Oasis")))

        val state = newSharedPlaylist(shareId).state.shown()

        assertEquals("Bob's gig", (state.status as SharedPlaylistUiState.Status.Loaded).playlist.title)
        assertFalse(state.showSharedByPro)
        assertFalse(state.notFoundMayBePrivate)
    }
}
