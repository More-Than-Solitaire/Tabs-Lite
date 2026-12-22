package com.gbros.tabslite.scenarios

import com.gbros.tabslite.ui.common.Message
import androidx.lifecycle.SavedStateHandle
import com.gbros.tabslite.LoadingState
import com.gbros.tabslite.data.playlist.Playlist
import com.gbros.tabslite.testing.TestApp
import com.gbros.tabslite.testing.TestTabScreen
import com.gbros.tabslite.ui.tab.TabPlaylistUiState
import com.gbros.tabslite.utilities.UsageMetrics
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

/**
 * A tab opened from a playlist entry (Favorites, Popular or a user playlist): moving between the playlist's songs,
 * and the tab staying when its entry goes
 */
@RunWith(RobolectricTestRunner::class)
class PlaylistEntryTabTest {
    /** The freshly installed app this test runs on. */
    @get:Rule
    val app = TestApp()

    /**
     * A playlist named [title] holding [songs], added in that order from each tab's screen
     */
    private fun TestApp.playlistOf(title: String, vararg songs: String): Int {
        newHome().createPlaylist(title)
        val playlist = newHome().state.shown().playlists.single { it.title == title }
        for (song in songs) {
            val tab = backend.addTab(songName = song, artistName = "Artist")
            newTabScreen(tab.tabId).addToPlaylist(playlist)
            settle()
        }
        return playlist.playlistId
    }

    /** The entry IDs of the songs in the playlist with [playlistId], in order */
    private fun TestApp.entriesIn(playlistId: Int): List<Int> = newPlaylistScreen(playlistId).state.shown().songs.map { it.entry.entryId }

    /** The song names the playlist screen shows for [playlistId], in order. */
    private fun TestApp.songsIn(playlistId: Int): List<String> = newPlaylistScreen(playlistId).state.shown().songs.map { it.tab.songName }

    /** Check that [screen] shows the song named [song], with its content, and no error */
    private fun TestApp.assertShows(screen: TestTabScreen, song: String) {
        val shown = screen.state.shown()
        assertEquals(song, shown.tab?.songName)
        assertTrue("the tab's content is shown", shown.content.isNotEmpty())
        assertEquals(LoadingState.Success, shown.loadingState)
    }

    @Test
    fun nextAndPreviousGoThroughAPlaylist() = app.scenario {
        val gig = playlistOf("Gig", "Creep", "Hallelujah", "Wonderwall")
        val (creep, hallelujah, wonderwall) = entriesIn(gig)

        val first = newPlaylistEntryScreen(creep)
        assertShows(first, "Creep")
        assertEquals(TabPlaylistUiState("Gig", nextEntryId = hallelujah, previousEntryId = null), first.state.shown().playlist)

        // as the next button does
        val second = newPlaylistEntryScreen(first.state.shown().playlist!!.nextEntryId!!)
        assertShows(second, "Hallelujah")
        assertEquals(TabPlaylistUiState("Gig", nextEntryId = wonderwall, previousEntryId = creep), second.state.shown().playlist)

        val last = newPlaylistEntryScreen(second.state.shown().playlist!!.nextEntryId!!)
        assertShows(last, "Wonderwall")
        assertEquals(TabPlaylistUiState("Gig", nextEntryId = null, previousEntryId = hallelujah), last.state.shown().playlist)

        // and back again
        val back = newPlaylistEntryScreen(last.state.shown().playlist!!.previousEntryId!!)
        assertShows(back, "Hallelujah")
    }

    @Test
    fun aTabAddedToAPlaylistGoesOnAsItsLastSong() = app.scenario {
        val gig = playlistOf("Gig", "Creep")
        val hallelujah = backend.addTab(songName = "Hallelujah", artistName = "Artist")
        val screen = newTabScreen(hallelujah.tabId, from = UsageMetrics.TabSource.SEARCH)
        assertNull(screen.state.shown().playlist)

        screen.addToPlaylist(newHome().state.shown().playlists.single { it.playlistId == gig })
        settle()
        val (creep, added) = entriesIn(gig)
        assertEquals(added, screen.state.shown().openPlaylistEntry)

        // as the screen then does
        screen.openedAsPlaylistEntry()
        assertNull(screen.state.shown().openPlaylistEntry)
        val entry = newPlaylistEntryScreen(added, from = UsageMetrics.TabSource.ADDED_TO_PLAYLIST)
        assertShows(entry, "Hallelujah")
        assertEquals(TabPlaylistUiState("Gig", nextEntryId = null, previousEntryId = creep), entry.state.shown().playlist)
    }

    @Test
    fun aTabFromAPlaylistStaysInItWhenAddedToAnother() = app.scenario {
        val gig = playlistOf("Gig", "Creep")
        newHome().createPlaylist("Practice")
        val practice = newHome().state.shown().playlists.single { it.title == "Practice" }
        val screen = newPlaylistEntryScreen(entriesIn(gig).single())

        screen.addToPlaylist(practice)
        settle()
        assertEquals(listOf("Creep"), songsIn(practice.playlistId))
        assertNull(screen.state.shown().openPlaylistEntry)
        assertEquals("Gig", screen.state.shown().playlist?.title)
        assertEquals(Message.SongsAddedToPlaylist to listOf("Practice"), screen.state.shown().userMessage?.let { it.message to it.formatArgs })
    }

    @Test
    fun aSongAloneInAPlaylistHasNeitherNextNorPrevious() = app.scenario {
        val gig = playlistOf("Gig", "Creep")

        val screen = newPlaylistEntryScreen(entriesIn(gig).single())

        assertEquals(TabPlaylistUiState("Gig", nextEntryId = null, previousEntryId = null), screen.state.shown().playlist)
    }

    @Test
    fun movingAndRemovingOtherSongsUpdatesNextAndPrevious() = app.scenario {
        val gig = playlistOf("Gig", "Creep", "Hallelujah", "Wonderwall", "Yesterday")
        val (creep, hallelujah, wonderwall, yesterday) = entriesIn(gig)
        val screen = newPlaylistEntryScreen(hallelujah)
        assertEquals(TabPlaylistUiState("Gig", nextEntryId = wonderwall, previousEntryId = creep), screen.state.shown().playlist)

        // Yesterday to the top: Yesterday, Creep, Hallelujah, Wonderwall
        newPlaylistScreen(gig).apply {
            state.shown()
            drag(fromIndex = 3, toIndex = 0)
        }
        settle()
        assertEquals(listOf("Yesterday", "Creep", "Hallelujah", "Wonderwall"), songsIn(gig))
        assertEquals(TabPlaylistUiState("Gig", nextEntryId = wonderwall, previousEntryId = creep), screen.state.shown().playlist)

        // Wonderwall just before Hallelujah: Yesterday, Creep, Wonderwall, Hallelujah
        newPlaylistScreen(gig).apply {
            state.shown()
            drop(wonderwall, hallelujah, after = false)
        }
        settle()
        assertEquals(TabPlaylistUiState("Gig", nextEntryId = null, previousEntryId = wonderwall), screen.state.shown().playlist)

        // remove Wonderwall: Yesterday, Creep, Hallelujah
        newPlaylistScreen(gig).apply {
            state.shown()
            remove(2)
        }
        settle()
        assertEquals(listOf("Yesterday", "Creep", "Hallelujah"), songsIn(gig))
        assertEquals(TabPlaylistUiState("Gig", nextEntryId = null, previousEntryId = creep), screen.state.shown().playlist)
        assertShows(screen, "Hallelujah")

        // and the links lead where they say
        assertShows(newPlaylistEntryScreen(screen.state.shown().playlist!!.previousEntryId!!), "Creep")
        assertEquals(TabPlaylistUiState("Gig", nextEntryId = creep, previousEntryId = null), newPlaylistEntryScreen(yesterday).state.shown().playlist)
    }

    @Test
    fun aSongRemovedFromItsPlaylistWhileOpenStaysShownWithoutNextAndPrevious() = app.scenario {
        val gig = playlistOf("Gig", "Creep", "Hallelujah", "Wonderwall")
        val (_, hallelujah, _) = entriesIn(gig)
        val screen = newPlaylistEntryScreen(hallelujah)
        screen.transposeUp()
        settle()

        newPlaylistScreen(gig).apply {
            state.shown()
            remove(1)
        }
        settle()

        assertShows(screen, "Hallelujah")
        assertNull("no next or previous for a song no longer in the playlist", screen.state.shown().playlist)
        assertEquals(1, screen.state.shown().transpose)
        assertEquals(listOf("Creep", "Wonderwall"), songsIn(gig))

        // it can still be added to Favorites
        screen.tapFavorite()
        settle()
        assertEquals(true, screen.state.shown().isFavorite)
        assertEquals(listOf("Hallelujah"), newHome().state.shown().favorites.songs.map { it.tab.songName })
    }

    @Test
    fun aSongStaysShownWhenItsPlaylistIsDeleted() = app.scenario {
        val gig = playlistOf("Gig", "Creep", "Hallelujah")
        val (creep, _) = entriesIn(gig)
        val screen = newPlaylistEntryScreen(creep)
        assertEquals("Gig", screen.state.shown().playlist?.title)

        newPlaylistScreen(gig).delete()
        settle()

        assertShows(screen, "Creep")
        assertNull(screen.state.shown().playlist)
        screen.tapFavorite()
        settle()
        assertEquals(true, screen.state.shown().isFavorite)
    }

    @Test
    fun favoritesAndPopularHaveNoNextAndPrevious() = app.scenario {
        backend.addTab(songName = "Creep", artistName = "Radiohead", votes = 20)
        backend.addTab(songName = "Hallelujah", artistName = "Jeff Buckley", votes = 10)
        refreshPopular()
        val popular = newHome().state.shown().popular.songs
        for (song in popular) {
            newTabScreen(song.tab.tabId).tapFavorite()
            settle()
        }

        for (song in newHome().state.shown().favorites.songs + newHome().state.shown().popular.songs) {
            val screen = newPlaylistEntryScreen(song.entry.entryId)
            assertShows(screen, song.tab.songName)
            assertNull(screen.state.shown().playlist)
        }
    }

    @Test
    fun unfavoritingATabOpenedFromFavoritesKeepsItShown() = app.scenario {
        val wonderwall = backend.addTab(songName = "Wonderwall", artistName = "Oasis")
        newTabScreen(wonderwall.tabId).apply {
            tapFavorite()
            settle()
            transposeUp()
            transposeUp()
        }
        settle()
        val screen = newPlaylistEntryScreen(newHome().state.shown().favorites.songs.single().entry.entryId)
        assertEquals(true, screen.state.shown().isFavorite)

        screen.tapFavorite()
        settle()

        assertShows(screen, "Wonderwall")
        assertEquals(false, screen.state.shown().isFavorite)
        assertEquals(2, screen.state.shown().transpose)
        assertEquals(emptyList<String>(), newHome().state.shown().favorites.songs.map { it.tab.songName })

        // and back into Favorites, in the key it's shown in
        screen.tapFavorite()
        settle()

        assertShows(screen, "Wonderwall")
        assertEquals(true, screen.state.shown().isFavorite)
        assertEquals(listOf("Wonderwall"), newHome().state.shown().favorites.songs.map { it.tab.songName })
        assertEquals(2, newTabScreen(wonderwall.tabId).state.shown().transpose)

        // transposing now changes the new favorite's key
        screen.transposeUp()
        settle()
        assertEquals(3, screen.state.shown().transpose)
        assertEquals(3, newTabScreen(wonderwall.tabId).state.shown().transpose)
    }

    @Test
    fun aPopularTabStaysShownWhenPopularRefreshes() = app.scenario {
        backend.addTab(songName = "Creep", artistName = "Radiohead", votes = 20)
        refreshPopular()
        val screen = newPlaylistEntryScreen(newHome().state.shown().popular.songs.single().entry.entryId)
        screen.transposeUp()
        screen.transposeUp()
        settle()

        // as at every launch, replacing every entry in Popular
        refreshPopular()

        assertShows(screen, "Creep")
        assertEquals(2, screen.state.shown().transpose)
        assertNull(screen.state.shown().playlist)

        // the heart still works
        screen.tapFavorite()
        settle()
        assertEquals(true, screen.state.shown().isFavorite)
        assertEquals(listOf("Creep"), newHome().state.shown().favorites.songs.map { it.tab.songName })
    }

    @Test
    fun aPopularTabComesBackAfterTheProcessStopsAndPopularRefreshes() = app.scenario {
        backend.addTab(songName = "Creep", artistName = "Radiohead", votes = 20)
        refreshPopular()
        val entryId = newHome().state.shown().popular.songs.single().entry.entryId
        val savedState = SavedStateHandle()
        val screen = newPlaylistEntryScreen(entryId, savedState = savedState)
        assertShows(screen, "Creep")

        val restored = stopProcess(screen, savedState)
        // the next launch refreshes Popular, so the entry the screen was opened with is gone
        refreshPopular()
        assertTrue(entryId !in newHome().state.shown().popular.songs.map { it.entry.entryId })

        val again = newPlaylistEntryScreen(entryId, savedState = restored)
        assertShows(again, "Creep")
        again.tapFavorite()
        settle()
        assertEquals(true, again.state.shown().isFavorite)
    }

    @Test
    fun aSongRemovedOnAnotherDeviceStaysShown() = app.scenario {
        val creep = backend.addTab(songName = "Creep", artistName = "Radiohead")
        val wonderwall = backend.addTab(songName = "Wonderwall", artistName = "Oasis")
        for (tab in listOf(creep, wonderwall)) newTabScreen(tab.tabId).state.shown() // downloaded here
        signInWithPro("pro-user")
        remotePlaylists.createOnAnotherDevice("pro-user", "Gig", listOf(creep.tabId, wonderwall.tabId))
        val gig = newHome().state.shown().playlists.single().playlistId
        val screen = newPlaylistEntryScreen(entriesIn(gig).last())
        assertShows(screen, "Wonderwall")
        assertEquals("Gig", screen.state.shown().playlist?.title)

        remotePlaylists.editOnAnotherDevice("pro-user", "Gig", listOf(creep.tabId))
        settle()

        assertEquals(listOf("Creep"), songsIn(gig))
        assertShows(screen, "Wonderwall")
        assertNull(screen.state.shown().playlist)
    }

    @Test
    fun aFavoriteRemovedAndAddedBackElsewhereStaysShownAsAFavorite() = app.scenario {
        val wonderwall = backend.addTab(songName = "Wonderwall", artistName = "Oasis")
        newTabScreen(wonderwall.tabId).tapFavorite()
        settle()
        val screen = newPlaylistEntryScreen(newHome().state.shown().favorites.songs.single().entry.entryId)

        // removed and added back from another screen
        newTabScreen(wonderwall.tabId).tapFavorite()
        settle()
        assertEquals(false, screen.state.shown().isFavorite)
        newTabScreen(wonderwall.tabId).tapFavorite()
        settle()

        assertShows(screen, "Wonderwall")
        assertEquals(true, screen.state.shown().isFavorite)
        assertEquals(Playlist.FAVORITES_PLAYLIST_ID, newHome().state.shown().favorites.songs.single().entry.playlistId)
    }
}
