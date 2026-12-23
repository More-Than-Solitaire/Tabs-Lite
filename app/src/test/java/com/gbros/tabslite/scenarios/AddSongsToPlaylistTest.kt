package com.gbros.tabslite.scenarios

import com.gbros.tabslite.ui.common.Message
import com.gbros.tabslite.testing.TestApp
import com.gbros.tabslite.testing.TestHomeScreen
import com.gbros.tabslite.ui.common.SortBy
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

/** Picking several songs from Favorites or a playlist and adding them to a playlist together. */
@RunWith(RobolectricTestRunner::class)
class AddSongsToPlaylistTest {
    /** The freshly installed app this test runs on. */
    @get:Rule
    val app = TestApp()

    /** Adds a new tab of [songName] to Favorites. */
    private fun TestApp.favorite(songName: String) {
        val tab = backend.addTab(songName = songName, artistName = "Artist")
        newTabScreen(tab.tabId).tapFavorite()
        settle()
    }

    /** Creates a playlist named [title] holding [songs] in order; returns its ID. */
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

    /** The song names the playlist screen shows for [playlistId], in order. */
    private fun TestApp.songsIn(playlistId: Int) = newPlaylistScreen(playlistId).state.shown().songs.map { it.tab.songName }

    /** The names of the songs picked in Favorites and Popular on [home]. */
    private fun TestApp.pickedSongs(home: TestHomeScreen): List<String> {
        val shown = home.state.shown()
        return (shown.favorites.songs + shown.popular.songs).filter { it.entry.entryId in shown.selection.selectedEntryIds }.map { it.tab.songName }
    }

    @Test
    fun songsPickedFromPopularStayPickedWhenItRefreshes() = app.scenario {
        backend.addTab(songName = "Creep", artistName = "Radiohead", votes = 20)
        backend.addTab(songName = "Hallelujah", artistName = "Jeff Buckley", votes = 10)
        refreshPopular()
        val gig = playlistOf("Gig")
        val home = newHome()
        home.pickSong("Creep")

        // Popular refreshes again (as just after launch), replacing every entry in it
        refreshPopular()

        assertEquals(listOf("Creep"), pickedSongs(home))
        home.addPickedSongsTo(home.state.shown().playlists.single())
        settle()
        assertEquals(listOf("Creep"), songsIn(gig))
        assertEquals(Message.SongsAddedToPlaylist, home.state.shown().userMessage?.message)
    }

    @Test
    fun thePlaylistLastAddedToIsOfferedFirst() = app.scenario {
        playlistOf("Christmas", "Silent Night")
        playlistOf("Sunday set", "Creep")
        val christmas = newHome().state.shown().playlists.single { it.title == "Christmas" }
        val tab = backend.addTab(songName = "Jingle Bells", artistName = "Artist")
        assertEquals("Sunday set", newTabScreen(tab.tabId).state.shown().addToPlaylist.playlists.first().title)

        newTabScreen(tab.tabId).also { it.state.shown() }.addToPlaylist(christmas)
        settle()

        assertEquals("Christmas", newTabScreen(tab.tabId).state.shown().addToPlaylist.playlists.first().title)
        assertEquals("Christmas", newHome().state.shown().selection.playlists.first().title)
    }

    @Test
    fun aPickedSongThatLeavesPopularIsUnpicked() = app.scenario {
        backend.addTab(songName = "Creep", artistName = "Radiohead", votes = 20)
        val hallelujah = backend.addTab(songName = "Hallelujah", artistName = "Jeff Buckley", votes = 10)
        refreshPopular()
        val gig = playlistOf("Gig")
        val home = newHome()
        home.pickSong("Creep")

        backend.topTabIds = listOf(hallelujah.tabId)
        refreshPopular()

        assertEquals(emptyList<String>(), pickedSongs(home))
        // nothing is added, so the screen doesn't say anything was
        home.addPickedSongsTo(home.state.shown().playlists.single())
        settle()
        assertEquals(emptyList<String>(), songsIn(gig))
        assertNull(home.state.shown().userMessage)
    }

    @Test
    fun pickedFavoritesAreAddedToAPlaylistInTheOrderShown() = app.scenario {
        favorite("Creep")
        favorite("Hallelujah")
        favorite("Wonderwall")
        val gig = playlistOf("Gig")

        val home = newHome()
        home.sortFavorites(SortBy.Name)
        settle()
        home.pickSong("Wonderwall")
        home.pickSong("Creep")
        assertEquals(2, home.state.shown().selection.selectedEntryIds.size)

        home.addPickedSongsTo(home.state.shown().playlists.single())
        settle()

        assertEquals(listOf("Creep", "Wonderwall"), songsIn(gig))
        val shown = home.state.shown()
        assertFalse(shown.selection.isSelecting)
        assertEquals(listOf("Creep", "Hallelujah", "Wonderwall"), shown.favorites.songs.map { it.tab.songName })
        assertEquals(Message.SongsAddedToPlaylist to listOf("Gig"), shown.userMessage?.let { it.message to it.formatArgs })
    }

    @Test
    fun songsKeepTheirTranspositionWhenAddedFromFavorites() = app.scenario {
        val wonderwall = backend.addTab(songName = "Wonderwall", artistName = "Oasis")
        newTabScreen(wonderwall.tabId).apply {
            tapFavorite()
            settle()
            transposeUp()
        }
        settle()
        val gig = playlistOf("Gig")

        val home = newHome()
        home.state.shown()
        home.pickSong("Wonderwall")
        home.addPickedSongsTo(home.state.shown().playlists.single())
        settle()

        val entry = newPlaylistScreen(gig).state.shown().songs.single().entry
        assertEquals(1, newPlaylistEntryScreen(entry.entryId).state.shown().transpose)
    }

    @Test
    fun pickedSongsAreCopiedFromOnePlaylistToAnother() = app.scenario {
        val gig = playlistOf("Gig", "Creep", "Hallelujah", "Wonderwall")
        val practice = playlistOf("Practice", "Yesterday")

        val gigScreen = newPlaylistScreen(gig)
        gigScreen.state.shown()
        gigScreen.pickSong(2)
        gigScreen.pickSong(0)
        gigScreen.pickSong(1)
        gigScreen.pickSong(1)  // unpicked again

        // a playlist isn't offered as somewhere to add its own songs
        val selection = gigScreen.state.shown().selection
        assertEquals(listOf("Practice"), selection.playlists.map { it.title })

        gigScreen.addPickedSongsTo(selection.playlists.single())
        settle()

        assertEquals(listOf("Yesterday", "Creep", "Wonderwall"), songsIn(practice))
        assertEquals(listOf("Creep", "Hallelujah", "Wonderwall"), songsIn(gig))
        assertEquals(Message.SongsAddedToPlaylist to listOf("Practice"), gigScreen.state.shown().userMessage?.let { it.message to it.formatArgs })
    }

    @Test
    fun pickedSongsCanGoToANewPlaylist() = app.scenario {
        val gig = playlistOf("Gig", "Creep", "Hallelujah")

        val gigScreen = newPlaylistScreen(gig)
        gigScreen.state.shown()
        gigScreen.pickSong(1)
        gigScreen.createPlaylistForPickedSongs("Encore")
        settle()
        assertEquals("Encore", gigScreen.state.shown().selection.targetPlaylist?.title)

        gigScreen.confirmAddPickedSongs()
        settle()

        val encore = newHome().state.shown().playlists.single { it.title == "Encore" }
        assertEquals(listOf("Hallelujah"), songsIn(encore.playlistId))
    }

    @Test
    fun clearingThePickedSongsAddsNothing() = app.scenario {
        val gig = playlistOf("Gig", "Creep")
        playlistOf("Practice")

        val gigScreen = newPlaylistScreen(gig)
        gigScreen.state.shown()
        gigScreen.pickSong(0)
        gigScreen.clearPickedSongs()

        assertFalse(gigScreen.state.shown().selection.isSelecting)
    }

    @Test
    fun aPickedFavoriteThatsRemovedIsUnpicked() = app.scenario {
        favorite("Creep")
        val hallelujah = backend.addTab(songName = "Hallelujah", artistName = "Artist")
        newTabScreen(hallelujah.tabId).tapFavorite()
        settle()
        val home = newHome()
        home.pickSong("Creep")
        home.pickSong("Hallelujah")

        newTabScreen(hallelujah.tabId).tapFavorite()
        settle()

        assertEquals(listOf("Creep"), pickedSongs(home))
        assertEquals(1, home.state.shown().selection.selectedEntryIds.size)
    }
}
