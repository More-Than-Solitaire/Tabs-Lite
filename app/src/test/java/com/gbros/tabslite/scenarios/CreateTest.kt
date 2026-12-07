package com.gbros.tabslite.scenarios

import com.gbros.tabslite.LoadingState
import com.gbros.tabslite.data.tab.SongGenre
import com.gbros.tabslite.data.tab.TabDifficulty
import com.gbros.tabslite.testing.TestApp
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class CreateTest {
    @get:Rule
    val app = TestApp()

    @Test
    fun aNewSongNeedsAKnownArtistAndAGenre() = app.scenario {
        backend.addTab(songName = "Wonderwall", artistName = "Oasis")
        val screen = newCreateSong("Live Forever")
        assertEquals("Live Forever", screen.songName)
        assertFalse(screen.state.shown().canCreate)

        screen.enterArtist("Oasis")
        assertEquals(LoadingState.Success, screen.state.shown().artistFetchState)
        assertFalse(screen.state.shown().canCreate)  // no genre yet

        screen.chooseGenre(SongGenre.Rock)
        assertTrue(screen.state.shown().canCreate)

        screen.create()
        val created = screen.state.shown()
        assertEquals(LoadingState.Success, created.songCreationState)
        assertTrue(backend.hasSong("Live Forever"))
    }

    @Test
    fun anUnknownArtistCanBeCreated() = app.scenario {
        val screen = newCreateSong("First Song")

        screen.enterArtist("Brand New Band")
        assertTrue(screen.state.shown().artistFetchState is LoadingState.Error)

        screen.createArtist()
        assertEquals(LoadingState.Success, screen.state.shown().artistFetchState)
    }

    @Test
    fun aSubmittedTabIsSavedToFavorites() = app.scenario {
        val wonderwall = backend.addTab(songName = "Wonderwall", artistName = "Oasis")
        val screen = newCreateTab(wonderwall.songId)
        assertEquals("Wonderwall", screen.state.shown().songName)
        assertFalse(screen.state.shown().canSubmit)

        screen.typeContent("[Verse]\n{ch:Em7}Today is gonna be the day")
        screen.difficultyUpdated(TabDifficulty.novice)
        assertTrue(screen.state.shown().canSubmit)

        screen.submitTab()
        val submitted = screen.state.shown()
        assertEquals(LoadingState.Success, submitted.submissionStatus)
        assertEquals(2, backend.tabsOf("Wonderwall").size)
        assertEquals(listOf(submitted.createdTabId), newHome().state.shown().favorites.songs.map { it.tab.tabId })
    }

    @Test
    fun aTabCanStartFromAnotherVersion() = app.scenario {
        val wonderwall = backend.addTab(songName = "Wonderwall", artistName = "Oasis", content = "[Intro]\n{ch:Em7} {ch:G}", capo = 2, versionDescription = "Played with a capo on 2")

        val screen = newCreateTab(wonderwall.songId, startingTabId = wonderwall.tabId)

        assertEquals("[Intro]\n{ch:Em7} {ch:G}", screen.content)
        assertEquals(2, screen.state.shown().capo)
        assertEquals("Played with a capo on 2", screen.description)
    }

    @Test
    fun aSubmittedTabShowsItsDescription() = app.scenario {
        val wonderwall = backend.addTab(songName = "Wonderwall", artistName = "Oasis")
        val screen = newCreateTab(wonderwall.songId)
        screen.typeContent("[Verse]\n{ch:Em7}Today is gonna be the day")
        screen.difficultyUpdated(TabDifficulty.novice)
        screen.versionDescriptionUpdated("Recorded in 1995. This version leaves out the cello part.")

        screen.submitTab()
        val createdTabId = screen.state.shown().createdTabId!!

        assertEquals("Recorded in 1995. This version leaves out the cello part.", newTabScreen(createdTabId).state.shown().tab?.versionDescription)
    }
}
