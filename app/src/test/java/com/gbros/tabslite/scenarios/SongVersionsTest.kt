package com.gbros.tabslite.scenarios

import com.gbros.tabslite.testing.TestApp
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class SongVersionsTest {
    @get:Rule
    val app = TestApp()

    @Test
    fun aSongShowsEveryVersionMostVotedFirst() = app.scenario {
        val first = backend.addTab(songName = "Wonderwall", artistName = "Oasis", version = 1, votes = 10)
        backend.addTab(songName = "Wonderwall", artistName = "Oasis", version = 2, votes = 50)
        backend.addTab(songName = "Wonderwall", artistName = "Oasis", version = 3, votes = 20)
        backend.addTab(songName = "Wonderwall", artistName = "Ryan Adams", version = 1, votes = 99)

        val state = newSongVersions(first.songId).state.shown()

        assertEquals("Wonderwall", state.songName)
        assertEquals(listOf(2, 3, 1), state.versions.map { it.version })
    }

    @Test
    fun theSearchBarShowsTheSongName() = app.scenario {
        val tab = backend.addTab(songName = "Creep", artistName = "Radiohead")

        assertEquals("Creep", newSongVersions(tab.songId).searchBarQuery.shown())
    }
}
