package com.gbros.tabslite.scenarios

import com.gbros.tabslite.LoadingState
import com.gbros.tabslite.data.tab.SongGenre
import com.gbros.tabslite.data.tab.TabDifficulty
import com.gbros.tabslite.data.tab.TabTuning
import com.gbros.tabslite.testing.FakeTabsBackend
import com.gbros.tabslite.testing.TestApp
import com.gbros.tabslite.ui.common.Message
import com.gbros.tabslite.ui.create.ArtistMatch
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

/**
 * What screens tell the user when something goes wrong unexpectedly
 */
@RunWith(RobolectricTestRunner::class)
class ErrorMessagesTest {
    /** The freshly installed app this test runs on. */
    @get:Rule
    val app = TestApp()

    @Test
    fun anUnexpectedSearchErrorSaysSo() = app.scenario {
        backend.failure = FakeTabsBackend.Failure.Unexpected

        assertEquals(LoadingState.Error(Message.SearchUnexpectedError), newSearch("Wonderwall").state.shown().loadingState)
    }

    @Test
    fun anUnexpectedTabErrorShowsWhatWentWrong() = app.scenario {
        val wonderwall = backend.addTab(songName = "Wonderwall", artistName = "Oasis")
        backend.failure = FakeTabsBackend.Failure.Unexpected

        assertEquals(
            LoadingState.Error(Message.TabLoadUnexpectedError, "Fake server: unexpected error"),
            newTabScreen(wonderwall.tabId).state.shown().loadingState
        )
    }

    @Test
    fun aNewSongsArtistThatCantBeLookedUpIsLookedUpAgainOnSubmitting() = app.scenario {
        signIn("alice")
        backend.addTab(songName = "Wonderwall", artistName = "Oasis")
        val screen = newCreateTab()
        backend.failure = FakeTabsBackend.Failure.Unexpected

        screen.newSongUpdated("Live Forever", "Oasis", SongGenre.Other)
        assertEquals(ArtistMatch.Unknown, screen.state.shown().songPicker.artistMatch)
        assertTrue(screen.state.shown().songPicker.canPickNewSong)

        backend.failure = null
        screen.newSongPicked()
        screen.typeContent("[Verse]\n{ch:G}Maybe I don't really want to know")
        screen.difficultyUpdated(TabDifficulty.novice)
        screen.tuningUpdated(TabTuning.Standard)
        screen.submitTab()

        assertEquals(LoadingState.Success, screen.state.shown().submissionStatus)
        assertTrue(backend.hasSong("Live Forever"))
        assertEquals(1, backend.tabsOf("Live Forever").size)
    }

    @Test
    fun aNewSongThatCantBeAddedWithItsTabShowsWhatWentWrong() = app.scenario {
        signIn("alice")
        val screen = newCreateTab()
        screen.newSongUpdated("First Song", "Brand New Band", SongGenre.Other)
        screen.newSongPicked()
        screen.typeContent("[Verse]\n{ch:G}Hello")
        screen.difficultyUpdated(TabDifficulty.novice)
        screen.tuningUpdated(TabTuning.Standard)
        screen.state.shown()
        backend.failure = FakeTabsBackend.Failure.Unexpected

        screen.submitTab()

        assertEquals(LoadingState.Error(Message.ErrorCreatingSong, "Fake server: unexpected error"), screen.state.shown().submissionStatus)
        assertTrue(screen.state.shown().songIsNew)  // can be tried again
    }

}
