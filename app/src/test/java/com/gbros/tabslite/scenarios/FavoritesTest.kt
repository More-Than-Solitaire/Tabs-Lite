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

        assertEquals(true, tabScreen.isFavorite.shown())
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

        assertEquals(2, newTabScreen(wonderwall.tabId).transpose.shown())

        // and the same when it's opened from Favorites
        val favorite = newHome().state.shown().favorites.songs.single()
        val fromFavorites = newPlaylistEntryScreen(favorite.entry.entryId)
        assertEquals(2, fromFavorites.transpose.shown())
        assertEquals("Wonderwall", fromFavorites.songName.shown())
    }
}
