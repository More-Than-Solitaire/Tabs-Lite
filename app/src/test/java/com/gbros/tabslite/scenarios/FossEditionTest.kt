package com.gbros.tabslite.scenarios

import com.gbros.tabslite.Edition
import com.gbros.tabslite.LoadingState
import com.gbros.tabslite.data.chord.Instrument
import com.gbros.tabslite.data.tuner.TunerInstrument
import com.gbros.tabslite.data.tuner.TuningPresets
import com.gbros.tabslite.testing.TestApp
import com.gbros.tabslite.ui.common.CreateOnWeb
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
 * The free software edition, which has no accounts: what would need one is hidden (not locked),
 * creating and editing tabs happens on tabslite.com, and only playlists shared with a link open
 */
@RunWith(RobolectricTestRunner::class)
class FossEditionTest {
    @get:Rule
    val app = TestApp(Edition.FOSS)

    @Test
    fun theHomeMenuCreatesOnTheWebAndHasNoAccountOrPro() = app.scenario {
        val home = newHome().state.shown()

        // the menu hides the account entry and Import, and Create opens the website
        assertFalse(home.accountsAvailable)
        assertFalse(home.isPlus)
        assertEquals("https://tabslite.com/create", CreateOnWeb.CREATE)
    }

    @Test
    fun theTabScreenHasNoRatingNotesOrEditingInPlace() = app.scenario {
        val tab = backend.addTab("Wonderwall", "Oasis")

        val state = newTabScreen(tab.tabId).state.shown()

        assertTrue(state.loadingState is LoadingState.Success)
        assertFalse(state.accountsAvailable)
        assertFalse(state.canRate)
        assertFalse(state.canEditNote)
        assertFalse(state.canEditOwn)
        assertNull(state.myRating)
        assertNull(state.myNote)
        // editing opens the website instead
        assertEquals("https://tabslite.com/create/tab?song=${tab.songId}&from=${tab.tabId}", CreateOnWeb.newVersion(tab.songId, tab.tabId))
        assertEquals("https://tabslite.com/create/tab?song=${tab.songId}&fix=${tab.tabId}", CreateOnWeb.suggestFix(tab.songId, tab.tabId))
    }

    @Test
    fun signingInOnTheServerDoesNothing() = app.scenario {
        // there's no way to sign in, so even an account the server knows never shows up
        signInWithPro("alice")
        val tab = backend.addTab("Wonderwall", "Oasis")

        val state = newTabScreen(tab.tabId).state.shown()

        assertFalse(state.canRate)
        assertFalse(state.chords.isPlus)
    }

    @Test
    fun proFeaturesAreHiddenNotLocked() = app.scenario {
        val tab = backend.addTab("Wonderwall", "Oasis")
        val chords = newTabScreen(tab.tabId).state.shown().chords
        assertFalse(chords.proAvailable)
        assertFalse(chords.simplify.proAvailable)
        assertEquals(Instrument.Guitar, chords.instrument)

        assertFalse(newAdvancedSettings().state.shown().proAvailable)
        assertFalse(newTuner().state.shown().proAvailable)

        val picker = newTuningPicker(TunerInstrument.Guitar).state.shown()
        assertFalse(picker.proAvailable)
        assertFalse(picker.shows(TunerInstrument.Guitar7))
        assertTrue(picker.shows(TunerInstrument.Guitar))
        assertTrue(picker.shows(TuningPresets.GUITAR_STANDARD))
        assertTrue(TuningPresets.forInstrument(TunerInstrument.Guitar).filter(picker::shows).all { it.isAvailable(isPlus = false) })
    }

    @Test
    fun playlistsCantBeShared() = app.scenario {
        newHome().createPlaylist("Gig")
        val playlist = newHome().state.shown().playlists.single { it.title == "Gig" }

        assertFalse(newPlaylistScreen(playlist.playlistId).state.shown().accountsAvailable)
    }

    @Test
    fun aPlaylistSharedWithALinkOpens() = app.scenario {
        val tab = backend.addTab("Wonderwall", "Oasis")
        val shareId = remotePlaylists.shareFromAnotherAccount("bob", "Bob's gig", mapOf(tab.tabId to ("Wonderwall" to "Oasis")))

        val state = newSharedPlaylist(shareId).state.shown()

        val loaded = state.status as SharedPlaylistUiState.Status.Loaded
        assertEquals("Bob's gig", loaded.playlist.title)
        assertFalse(state.accountsAvailable)
    }

    @Test
    fun aPrivatePlaylistShowsNotFound() = app.scenario {
        // a playlist shared with people rather than a link, as from an invite link (whose invite is ignored)
        val tab = backend.addTab("Wonderwall", "Oasis")
        val shareId = remotePlaylists.shareFromAnotherAccount("bob", "Bob's gig", mapOf(tab.tabId to ("Wonderwall" to "Oasis")))
        remotePlaylists.stopSharingFromAnotherAccount(shareId)

        val state = newSharedPlaylist(shareId).state.shown()

        assertEquals(SharedPlaylistUiState.Status.NotFound, state.status)
        assertFalse(state.accountsAvailable)
    }

    @Test
    fun searchAddsSongsOnTheWeb() = app.scenario {
        assertFalse(newSearch("wonderwall").state.shown().accountsAvailable)
        assertEquals("https://tabslite.com/create/song?name=Wonder%20wall", CreateOnWeb.newSong(" Wonder wall "))
    }
}

/**
 * The full edition shows what needs an account, as it always has
 */
@RunWith(RobolectricTestRunner::class)
class FullEditionTest {
    @get:Rule
    val app = TestApp()

    @Test
    fun accountsAndProAreAvailable() = app.scenario {
        val tab = backend.addTab("Wonderwall", "Oasis")
        assertTrue(newHome().state.shown().accountsAvailable)
        val tabState = newTabScreen(tab.tabId).state.shown()
        assertTrue(tabState.accountsAvailable)
        assertTrue(tabState.chords.proAvailable)
        assertTrue(tabState.chords.simplify.proAvailable)
        assertTrue(newAdvancedSettings().state.shown().proAvailable)
        assertTrue(newTuningPicker().state.shown().shows(TunerInstrument.Guitar7))

        signIn("alice")
        assertTrue(newTabScreen(tab.tabId).state.shown().canRate)
    }
}
