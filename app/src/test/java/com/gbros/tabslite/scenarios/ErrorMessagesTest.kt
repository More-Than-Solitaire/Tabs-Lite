package com.gbros.tabslite.scenarios

import com.gbros.tabslite.LoadingState
import com.gbros.tabslite.data.tab.SongGenre
import com.gbros.tabslite.data.tab.TabDifficulty
import com.gbros.tabslite.data.tab.TabTuning
import com.gbros.tabslite.testing.FakeTabsBackend
import com.gbros.tabslite.testing.TestApp
import com.gbros.tabslite.ui.common.Message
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
    fun anUnexpectedArtistLookupErrorShowsWhatWentWrong() = app.scenario {
        signIn("alice")
        val screen = newCreateSong("Live Forever")
        backend.failure = FakeTabsBackend.Failure.Unexpected

        screen.enterArtist("Oasis")

        assertEquals(LoadingState.Error(Message.ErrorFetchingArtistId, "Fake server: unexpected error"), screen.state.shown().artistFetchState)
    }

    @Test
    fun aFailedNewArtistShowsWhatWentWrong() = app.scenario {
        signIn("alice")
        val screen = newCreateSong("First Song")
        screen.enterArtist("Brand New Band")
        screen.state.shown()
        backend.failure = FakeTabsBackend.Failure.Unexpected

        screen.createArtist()

        assertEquals(LoadingState.Error(Message.ErrorCreatingArtist, "Fake server: unexpected error"), screen.state.shown().artistFetchState)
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

    @Test
    fun aFailedNewSongShowsWhatWentWrong() = app.scenario {
        signIn("alice")
        backend.addTab(songName = "Wonderwall", artistName = "Oasis")
        val screen = newCreateSong("Live Forever")
        screen.enterArtist("Oasis")
        screen.chooseGenre(SongGenre.Rock)
        screen.state.shown()
        backend.failure = FakeTabsBackend.Failure.Unexpected

        screen.create()

        assertEquals(LoadingState.Error(Message.ErrorCreatingSong, "Fake server: unexpected error"), screen.state.shown().songCreationState)
    }
}
