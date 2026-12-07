package com.gbros.tabslite.scenarios

import com.gbros.tabslite.testing.TestApp
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class FavoritesTest {
    @get:Rule
    val app = TestApp()

    @Test
    fun favoritingATabPutsItInFavorites() = app.scenario {
        val wonderwall = backend.addTab(songName = "Wonderwall", artistName = "Oasis")
        assertEquals(emptyList<String>(), newHome().state.shown().favorites.songs.map { it.tab.songName })

        val tabScreen = newTabScreen(wonderwall.tabId)
        tabScreen.tapFavorite()

        assertEquals(true, tabScreen.state.shown().isFavorite)
        assertEquals(listOf("Wonderwall"), newHome().state.shown().favorites.songs.map { it.tab.songName })
    }

    @Test
    fun aFavoriteRemembersItsTransposition() = app.scenario {
        val wonderwall = backend.addTab(songName = "Wonderwall", artistName = "Oasis")
        newTabScreen(wonderwall.tabId).apply {
            tapFavorite()
            settle()
            transposeUp()
            settle()
            transposeUp()
        }
        settle()

        assertEquals(2, newTabScreen(wonderwall.tabId).state.shown().transpose)

        // and the same when it's opened from Favorites
        val favorite = newHome().state.shown().favorites.songs.single()
        val fromFavorites = newPlaylistEntryScreen(favorite.entry.entryId)
        assertEquals(2, fromFavorites.state.shown().transpose)
        assertEquals("Wonderwall", fromFavorites.state.shown().tab?.songName)
    }
}
