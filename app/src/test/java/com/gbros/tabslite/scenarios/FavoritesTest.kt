package com.gbros.tabslite.scenarios

import com.gbros.tabslite.data.playlist.Playlist
import com.gbros.tabslite.testing.FakeTabsBackend
import com.gbros.tabslite.testing.TestApp
import com.gbros.tabslite.testing.TestHomeScreen
import com.gbros.tabslite.ui.common.Message
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.TestScope
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

/** Adding tabs to and removing them from Favorites, and the key each favorite remembers. */
@RunWith(RobolectricTestRunner::class)
class FavoritesTest {
    /** The freshly installed app this test runs on. */
    @get:Rule
    val app = TestApp()

    @Test
    fun favoritingATabPutsItInFavorites() = app.scenario {
        val wonderwall = backend.addTab(songName = "Wonderwall", artistName = "Oasis")
        assertEquals(emptyList<String>(), newHome().state.shown().favorites.songs.map { it.tab.songName })

        val tabScreen = newTabScreen(wonderwall.tabId)
        tabScreen.onFavoriteButtonClick()

        assertEquals(true, tabScreen.state.shown().isFavorite)
        assertEquals(listOf("Wonderwall"), newHome().state.shown().favorites.songs.map { it.tab.songName })
    }

    @Test
    fun unfavoritingATabKeepsTheOtherFavoritesInOrder() = app.scenario {
        val songs = listOf("Creep", "Hallelujah", "Wonderwall", "Yesterday").map { backend.addTab(songName = it, artistName = "Artist") }
        for (song in songs) {
            newTabScreen(song.tabId).onFavoriteButtonClick()
            settle()
        }
        // reversed, so the order differs from the order they were added in
        newPlaylistScreen(Playlist.FAVORITES_PLAYLIST_ID).apply {
            val (creep, hallelujah, wonderwall, yesterday) = state.shown().songs.map { it.entry.entryId }
            drop(yesterday, creep, after = false)
            drop(wonderwall, yesterday)
            drop(hallelujah, wonderwall)
        }
        settle()
        assertEquals(listOf("Yesterday", "Wonderwall", "Hallelujah", "Creep"), newHome().state.shown().favorites.songs.map { it.tab.songName })

        // the first and a middle one
        newTabScreen(songs[3].tabId).onFavoriteButtonClick()
        settle()
        newTabScreen(songs[1].tabId).onFavoriteButtonClick()
        settle()

        assertEquals(listOf("Wonderwall", "Creep"), newHome().state.shown().favorites.songs.map { it.tab.songName })
    }

    @Test
    fun aFavoriteRemembersItsTransposition() = app.scenario {
        val wonderwall = backend.addTab(songName = "Wonderwall", artistName = "Oasis")
        newTabScreen(wonderwall.tabId).apply {
            onFavoriteButtonClick()
            settle()
            onTransposeUpClick()
            settle()
            onTransposeUpClick()
        }
        settle()

        assertEquals(2, newTabScreen(wonderwall.tabId).state.shown().transpose)

        // and the same when it's opened from Favorites
        val favorite = newHome().state.shown().favorites.songs.single()
        val fromFavorites = newPlaylistEntryScreen(favorite.entry.entryId)
        assertEquals(2, fromFavorites.state.shown().transpose)
        assertEquals("Wonderwall", fromFavorites.state.shown().tab?.songName)
    }

    @Test
    fun quickTransposeTapsOnAFavoriteAllCount() = app.scenario {
        val wonderwall = backend.addTab(songName = "Wonderwall", artistName = "Oasis")
        newTabScreen(wonderwall.tabId).apply {
            onFavoriteButtonClick()
            settle()
            // no time for the first to be saved before the next
            onTransposeUpClick()
            onTransposeUpClick()
            onTransposeUpClick()
            assertEquals(3, state.shown().transpose)
        }
        settle()

        assertEquals(3, newTabScreen(wonderwall.tabId).state.shown().transpose)
    }

    @Test
    fun unfavoritingATransposedTabKeepsItsKey() = app.scenario {
        val wonderwall = backend.addTab(songName = "Wonderwall", artistName = "Oasis")
        val tabScreen = newTabScreen(wonderwall.tabId)
        tabScreen.onFavoriteButtonClick()
        settle()
        tabScreen.onTransposeUpClick()
        tabScreen.onTransposeUpClick()
        settle()

        tabScreen.onFavoriteButtonClick()
        settle()

        assertEquals(false, tabScreen.state.shown().isFavorite)
        assertEquals(2, tabScreen.state.shown().transpose)
    }

    @Test
    fun doubleTappingFavoriteAddsTheTabOnce() = app.scenario {
        val wonderwall = backend.addTab(songName = "Wonderwall", artistName = "Oasis")
        val tabScreen = newTabScreen(wonderwall.tabId)

        tabScreen.onFavoriteButtonClick()
        tabScreen.onFavoriteButtonClick()
        settle()

        assertEquals(true, tabScreen.state.shown().isFavorite)
        assertEquals(listOf("Wonderwall"), newHome().state.shown().favorites.songs.map { it.tab.songName })

        // and once that's saved, a tap removes it again
        tabScreen.onFavoriteButtonClick()
        settle()
        assertEquals(false, tabScreen.state.shown().isFavorite)
        assertEquals(emptyList<String>(), newHome().state.shown().favorites.songs.map { it.tab.songName })
    }

    @Test
    fun aFavoriteIsRemovedFromTheList() = app.scenario {
        for (name in listOf("Creep", "Wonderwall")) {
            newTabScreen(backend.addTab(songName = name, artistName = "Artist").tabId).onFavoriteButtonClick()
            settle()
        }
        val home = newHome()
        home.state.shown()

        home.removeFavorite("Creep")
        settle()

        assertEquals(listOf("Wonderwall"), home.state.shown().favorites.songs.map { it.tab.songName })

        // its message says it was shown before Undo can be tapped
        assertEquals(Message.SongRemovedFromFavorites, home.state.shown().userMessage?.message)
        home.messageShown()
        home.tapUndo()
        settle()
        assertEquals(setOf("Creep", "Wonderwall"), home.state.shown().favorites.songs.map { it.tab.songName }.toSet())
        assertNull(home.state.shown().userMessage)
    }

    @Test
    fun refreshingPopularShowsWhatsPopularNow() = app.scenario {
        backend.addTab(songName = "Creep", artistName = "Radiohead", votes = 5)
        val home = newHome()

        refresh(home)

        assertEquals(listOf("Creep"), home.state.shown().popular.songs.map { it.tab.songName })
        assertEquals(null, home.state.shown().userMessage)
    }

    @Test
    fun refreshingPopularOfflineSaysSoAndKeepsTheList() = app.scenario {
        backend.addTab(songName = "Creep", artistName = "Radiohead", votes = 5)
        val home = newHome()
        refresh(home)
        backend.failure = FakeTabsBackend.Failure.Offline

        refresh(home)

        assertEquals(Message.SearchNoInternet, home.state.shown().userMessage?.message)
        assertEquals(listOf("Creep"), home.state.shown().popular.songs.map { it.tab.songName })
    }

    /** Pulls Popular down and waits for it to finish */
    private fun TestApp.refresh(home: TestHomeScreen) {
        val refreshing = TestScope(dispatcher).launch { home.refreshPopular() }
        settle()
        assertTrue(refreshing.isCompleted)
    }
}
