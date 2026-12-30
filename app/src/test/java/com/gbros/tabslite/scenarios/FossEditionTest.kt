package com.gbros.tabslite.scenarios

import com.gbros.tabslite.Edition
import com.gbros.tabslite.LoadingState
import com.gbros.tabslite.data.chord.ChordTuning
import com.gbros.tabslite.data.chord.Instrument
import com.gbros.tabslite.data.sync.SharingRules
import com.gbros.tabslite.data.tuner.TunerInstrument
import com.gbros.tabslite.data.tuner.TuningPresets
import com.gbros.tabslite.testing.TestApp
import com.gbros.tabslite.ui.playlist.SharedPlaylistUiState
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

/**
 * The foss edition, which has no accounts: what needs one is hidden (not locked), tabs are created
 * and edited on tabslite.com, feedback is an email, and only playlists shared with a link open.
 */
@RunWith(RobolectricTestRunner::class)
class FossEditionTest {
    /** The freshly installed foss edition this test runs on. */
    @get:Rule
    val app = TestApp(Edition.FOSS)

    @Test
    fun theHomeMenuCreatesTabsOnTheWebWithoutAccountOrImport() = app.scenario {
        val home = newHome().state.shown()

        assertFalse(home.showAccount)
        assertFalse(home.showImportTab)
        assertEquals("https://tabslite.com/create", home.createTabOnWebUrl)
        assertTrue(home.sendsFeedbackByEmail)
        assertFalse(home.showLeaveReview)
        assertEquals(0, home.draftCount)
    }

    @Test
    fun theTabScreenHasNoRatingNotesOrEditingInPlace() = app.scenario {
        val tab = backend.addTab("Wonderwall", "Oasis")

        val state = newTabScreen(tab.tabId).state.shown()

        assertTrue(state.loadingState is LoadingState.Success)
        assertFalse(state.showRating)
        assertFalse(state.showNote)
        assertFalse(state.sharesPrivateTab)
        assertFalse(state.canEditOwn)
        assertTrue(state.reportsProblemsByEmail)
        // Edit tab opens the website
        assertEquals("https://tabslite.com/create/tab?song=${tab.songId}&from=${tab.tabId}", state.newVersionOnWebUrl)
        assertEquals("https://tabslite.com/create/tab?song=${tab.songId}&fix=${tab.tabId}", state.suggestFixOnWebUrl)
    }

    @Test
    fun smartScrollIsNotOfferedWithoutAccountsToSignInTo() = app.scenario {
        val tab = backend.addTab("Creep", "Radiohead", content = "[tab]{ch:G} {ch:B} {ch:C} {ch:Cm}\nline[/tab]")

        val state = newTabScreen(tab.tabId).state.shown()

        assertEquals(4, state.chordSequence.events.size)
        assertFalse(state.autoscroll.offersFollowChords)
    }

    @Test
    fun proInstrumentsAndTuningsAreLeftOutOfTheChordSheet() = app.scenario {
        val tab = backend.addTab("Wonderwall", "Oasis")

        val chords = newTabScreen(tab.tabId).state.shown().chords

        assertEquals(listOf(Instrument.Guitar, Instrument.Bass, Instrument.Ukulele, Instrument.Banjo), chords.instrumentOptions.take(4))
        assertFalse(Instrument.SevenStringGuitar in chords.instrumentOptions)
        assertTrue(chords.instrumentOptions.none { it.isPlus })
        assertEquals(listOf("E A D G B E"), chords.tuningOptions.map(ChordTuning::notes))
        assertFalse(chords.simplify.showCustomize)
    }

    @Test
    fun proSettingsAreHidden() = app.scenario {
        assertFalse(newAdvancedSettings().state.shown().showProSettings)
        assertFalse(newTuner().state.shown().showA4)
    }

    @Test
    fun theTuningPickerListsOnlyFreeTunings() = app.scenario {
        val picker = newTuningPicker(TunerInstrument.Guitar).state.shown()

        assertFalse(picker.shows(TunerInstrument.Guitar7))
        assertFalse(picker.shows(TunerInstrument.BaritoneGuitar))
        assertTrue(picker.shows(TunerInstrument.Guitar))
        assertEquals(listOf("guitar_standard", "guitar_drop_d"), picker.presetsFor(TunerInstrument.Guitar).map { it.id })
        assertFalse(picker.showCustomTunings)
        // the count on the instrument list matches the tunings listed
        assertEquals(2, picker.tuningCount(TunerInstrument.Guitar))
    }

    @Test
    fun playlistsCantBeShared() = app.scenario {
        newHome().createPlaylist("Gig")
        val playlist = newHome().state.shown().playlists.single { it.title == "Gig" }

        assertFalse(newPlaylistScreen(playlist.playlistId).state.shown().canShare)
    }

    @Test
    fun searchAddsSongsOnTheWeb() = app.scenario {
        assertEquals("https://tabslite.com/create?q=wonder%20wall", newSearch("wonder wall").state.shown().createTabOnWebUrl)
    }

    @Test
    fun aPlaylistSharedWithALinkOpensWithoutMentioningPro() = app.scenario {
        val tab = backend.addTab("Wonderwall", "Oasis")
        val shareId = remotePlaylists.shareFromAnotherAccount("bob", "Bob's gig", mapOf(tab.tabId to ("Wonderwall" to "Oasis")))

        val state = newSharedPlaylist(shareId).state.shown()

        val loaded = state.status as SharedPlaylistUiState.Status.Loaded
        assertEquals("Bob's gig", loaded.playlist.title)
        assertFalse(state.showSharedByPro)
    }

    @Test
    fun aPrivatePlaylistShowsNotFoundSayingItMayBePrivate() = app.scenario {
        val tab = backend.addTab("Wonderwall", "Oasis")
        val shareId = remotePlaylists.shareFromAnotherAccount("bob", "Bob's gig", mapOf(tab.tabId to ("Wonderwall" to "Oasis")))
        remotePlaylists.stopSharingFromAnotherAccount(shareId)

        val state = newSharedPlaylist(shareId).state.shown()

        assertEquals(SharedPlaylistUiState.Status.NotFound, state.status)
        assertTrue(state.notFoundMayBePrivate)
    }

    @Test
    fun anInviteLinkOpensWithoutTheSheetToJoin() = app.scenario {
        val tab = backend.addTab("Wonderwall", "Oasis")
        val shareId = remotePlaylists.shareFromAnotherAccount("bob", "Bob's gig", mapOf(tab.tabId to ("Wonderwall" to "Oasis")))
        remotePlaylists.stopSharingFromAnotherAccount(shareId)

        val playlistInvite = SharingRules.inviteLink(SharingRules.Target.Playlist, shareId, SharingRules.newSecret())
        assertNull(joinSheetFor(playlistInvite))
        assertEquals(SharedPlaylistUiState.Status.NotFound, newSharedPlaylist(shareId).state.shown().status)

        val tabInvite = SharingRules.inviteLink(SharingRules.Target.Tab, "private-tab", SharingRules.newSecret())
        assertNull(joinSheetFor(tabInvite))
    }
}

/** The full edition, which shows everything that needs an account. */
@RunWith(RobolectricTestRunner::class)
class FullEditionTest {
    /** The freshly installed full edition this test runs on. */
    @get:Rule
    val app = TestApp()

    @Test
    fun theHomeMenuHasTheAccountAndCreatesTabsInTheApp() = app.scenario {
        val home = newHome().state.shown()

        assertTrue(home.showAccount)
        assertTrue(home.showImportTab)
        assertNull(home.createTabOnWebUrl)
        assertFalse(home.sendsFeedbackByEmail)
        assertTrue(home.showLeaveReview)
    }

    @Test
    fun theTabScreenHasRatingNotesAndEditing() = app.scenario {
        val tab = backend.addTab("Wonderwall", "Oasis")
        signIn("alice")

        val state = newTabScreen(tab.tabId).state.shown()

        assertTrue(state.showRating)
        assertTrue(state.canRate)
        assertTrue(state.showNote)
        assertFalse(state.reportsProblemsByEmail)
        assertNull(state.newVersionOnWebUrl)
        assertNull(state.suggestFixOnWebUrl)
    }

    @Test
    fun privateTabsAreSharedWithPeople() = app.scenario {
        signIn("alice")
        val tab = backend.addPrivateTab(songName = "Secret Song", author = "alice")

        val state = newTabScreen(tab.tabId).state.shown()

        assertTrue(state.sharesPrivateTab)
        assertFalse(state.showRating)  // private tabs aren't rated
    }

    @Test
    fun proInstrumentsTuningsAndSettingsAreShown() = app.scenario {
        val tab = backend.addTab("Wonderwall", "Oasis")
        val chords = newTabScreen(tab.tabId).state.shown().chords
        assertEquals(Instrument.entries, chords.instrumentOptions)
        assertEquals(ChordTuning.forInstrument(Instrument.Guitar), chords.tuningOptions)
        assertTrue(chords.simplify.showCustomize)

        assertTrue(newAdvancedSettings().state.shown().showProSettings)
        assertTrue(newTuner().state.shown().showA4)

        val picker = newTuningPicker(TunerInstrument.Guitar).state.shown()
        assertTrue(picker.shows(TunerInstrument.Guitar7))
        assertEquals(TuningPresets.forInstrument(TunerInstrument.Guitar), picker.presetsFor(TunerInstrument.Guitar))
        assertTrue(picker.showCustomTunings)
        assertEquals(TuningPresets.forInstrument(TunerInstrument.Guitar).size, picker.tuningCount(TunerInstrument.Guitar))
    }

    @Test
    fun playlistsCanBeShared() = app.scenario {
        newHome().createPlaylist("Gig")
        val playlist = newHome().state.shown().playlists.single { it.title == "Gig" }

        assertTrue(newPlaylistScreen(playlist.playlistId).state.shown().canShare)
    }

    @Test
    fun searchAddsSongsInTheApp() = app.scenario {
        assertNull(newSearch("wonder wall").state.shown().createTabOnWebUrl)
    }

    @Test
    fun aPlaylistSharedWithALinkSaysAProUserSharedIt() = app.scenario {
        val tab = backend.addTab("Wonderwall", "Oasis")
        val shareId = remotePlaylists.shareFromAnotherAccount("bob", "Bob's gig", mapOf(tab.tabId to ("Wonderwall" to "Oasis")))

        val state = newSharedPlaylist(shareId).state.shown()

        assertTrue(state.status is SharedPlaylistUiState.Status.Loaded)
        assertTrue(state.showSharedByPro)
    }

    @Test
    fun aPrivatePlaylistShowsTheUsualNotFound() = app.scenario {
        val tab = backend.addTab("Wonderwall", "Oasis")
        val shareId = remotePlaylists.shareFromAnotherAccount("bob", "Bob's gig", mapOf(tab.tabId to ("Wonderwall" to "Oasis")))
        remotePlaylists.stopSharingFromAnotherAccount(shareId)

        val state = newSharedPlaylist(shareId).state.shown()

        assertEquals(SharedPlaylistUiState.Status.NotFound, state.status)
        assertFalse(state.notFoundMayBePrivate)
    }

    @Test
    fun anInviteLinkOffersToJoin() = app.scenario {
        val playlistInvite = SharingRules.inviteLink(SharingRules.Target.Playlist, "bobs-gig", SharingRules.newSecret())
        assertNotNull(joinSheetFor(playlistInvite))

        val tabInvite = SharingRules.inviteLink(SharingRules.Target.Tab, "private-tab", SharingRules.newSecret())
        assertNotNull(joinSheetFor(tabInvite))
    }
}
