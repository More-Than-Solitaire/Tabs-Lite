package com.gbros.tabslite.scenarios

import com.gbros.tabslite.testing.songsIn
import com.gbros.tabslite.ui.common.Message
import com.gbros.tabslite.testing.TestApp
import com.gbros.tabslite.testing.playlistOf
import com.gbros.tabslite.testing.TestHomeScreen
import com.gbros.tabslite.ui.common.SortBy
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

/** Picking several songs from Favorites, Popular or a playlist and adding them somewhere, or removing them, together. */
@RunWith(RobolectricTestRunner::class)
class AddSongsToPlaylistTest {
    /** The freshly installed app this test runs on. */
    @get:Rule
    val app = TestApp()

    /** Adds a new tab of [songName] to Favorites. */
    private fun TestApp.favorite(songName: String) {
        val tab = backend.addTab(songName = songName, artistName = "Artist")
        newTabScreen(tab.tabId).onFavoriteButtonClick()
        settle()
    }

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
        assertEquals("Sunday set", newTabScreen(tab.tabId).state.shown().playlistChecklist.playlists.first().title)

        newTabScreen(tab.tabId).also { it.state.shown() }.addToPlaylist(christmas)
        settle()

        assertEquals("Christmas", newTabScreen(tab.tabId).state.shown().playlistChecklist.playlists.first().title)
        assertEquals("Christmas", newHome().state.shown().selection.checklist.playlists.first().title)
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
            onFavoriteButtonClick()
            settle()
            onTransposeUpClick()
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
        assertEquals(listOf("Practice"), selection.checklist.playlists.map { it.title })

        gigScreen.addPickedSongsTo(selection.checklist.playlists.single())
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
        gigScreen.changePickedSongsPlaylists(tick = listOf("Encore"))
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
        gigScreen.clearSongSelection()

        assertFalse(gigScreen.state.shown().selection.isSelecting)
    }

    @Test
    fun aPickedFavoriteThatsRemovedIsUnpicked() = app.scenario {
        favorite("Creep")
        val hallelujah = backend.addTab(songName = "Hallelujah", artistName = "Artist")
        newTabScreen(hallelujah.tabId).onFavoriteButtonClick()
        settle()
        val home = newHome()
        home.pickSong("Creep")
        home.pickSong("Hallelujah")

        newTabScreen(hallelujah.tabId).onFavoriteButtonClick()
        settle()

        assertEquals(listOf("Creep"), pickedSongs(home))
        assertEquals(1, home.state.shown().selection.selectedEntryIds.size)
    }

    @Test
    fun pickedPopularSongsAreAddedToFavorites() = app.scenario {
        backend.addTab(songName = "Creep", artistName = "Radiohead", votes = 20)
        backend.addTab(songName = "Hallelujah", artistName = "Jeff Buckley", votes = 10)
        refreshPopular()
        val home = newHome()
        home.pickSong("Creep")
        home.pickSong("Hallelujah")
        val selection = home.state.shown().selection
        assertTrue(selection.canAddToFavorites)
        assertFalse("Popular's songs can't be removed", selection.canRemove)

        home.addSelectedSongsToFavorites()
        settle()

        val shown = home.state.shown()
        assertEquals(setOf("Creep", "Hallelujah"), shown.favorites.songs.map { it.tab.songName }.toSet())
        assertEquals(shown.popular.songs.map { it.tab.tabId }.toSet(), shown.favoriteTabIds)
        assertFalse(shown.selection.isSelecting)
        assertEquals(Message.SongsAddedToFavorites, shown.userMessage?.message)
    }

    @Test
    fun onlyThePickedSongsNotInFavoritesYetAreAdded() = app.scenario {
        val gig = playlistOf("Gig", "Creep", "Hallelujah")
        val gigScreen = newPlaylistScreen(gig)
        val creep = gigScreen.state.shown().songs.first().tab
        newTabScreen(creep.tabId).onFavoriteButtonClick()
        settle()

        assertEquals(setOf(creep.tabId), gigScreen.state.shown().favoriteTabIds)
        gigScreen.pickSong(0)
        assertFalse("already a favorite", gigScreen.state.shown().selection.canAddToFavorites)
        gigScreen.pickSong(1)
        assertTrue(gigScreen.state.shown().selection.canAddToFavorites)
        gigScreen.addSelectedSongsToFavorites()
        settle()

        assertEquals(listOf("Creep", "Hallelujah"), newHome().state.shown().favorites.songs.map { it.tab.songName }.sorted())
        assertEquals(listOf("Creep", "Hallelujah"), songsIn(gig))
        assertEquals(Message.SongsAddedToFavorites, gigScreen.state.shown().userMessage?.message)
    }

    @Test
    fun pickedSongsAreRemovedFromThePlaylist() = app.scenario {
        val gig = playlistOf("Gig", "Creep", "Hallelujah", "Wonderwall", "Yesterday")
        val gigScreen = newPlaylistScreen(gig)
        gigScreen.state.shown()
        // neighbours, so each one's links change while the other is removed
        gigScreen.pickSong(1)
        gigScreen.pickSong(2)
        assertTrue(gigScreen.state.shown().selection.canRemove)

        gigScreen.removeSelectedSongs()
        settle()

        assertEquals(listOf("Creep", "Yesterday"), songsIn(gig))
        assertFalse(gigScreen.state.shown().selection.isSelecting)
    }

    @Test
    fun pickedSongsAreRemovedFromFavorites() = app.scenario {
        favorite("Creep")
        favorite("Hallelujah")
        favorite("Wonderwall")
        val home = newHome()
        home.pickSong("Creep")
        home.pickSong("Wonderwall")
        val selection = home.state.shown().selection
        assertTrue(selection.canRemove)
        assertFalse(selection.canAddToFavorites)

        home.removeSelectedSongs()
        settle()

        assertEquals(listOf("Hallelujah"), home.state.shown().favorites.songs.map { it.tab.songName })
    }

    @Test
    fun songsPickedFromFavoritesAndPopularTogetherCantBeRemoved() = app.scenario {
        favorite("Hallelujah")
        backend.addTab(songName = "Creep", artistName = "Radiohead", votes = 20)
        refreshPopular()
        val home = newHome()
        home.pickSong("Hallelujah")
        home.pickSong("Creep")

        assertFalse(home.state.shown().selection.canRemove)
    }

    @Test
    fun theChecklistShowsWhichPlaylistsHaveTheTabAndChangesSeveralAtOnce() = app.scenario {
        val gig = playlistOf("Gig", "Creep")
        val practice = playlistOf("Practice")
        val encore = playlistOf("Encore")
        val screen = newPlaylistEntryScreen(newPlaylistScreen(gig).state.shown().songs.single().entry.entryId)
        assertEquals(setOf(gig), screen.state.shown().playlistChecklist.withAll)

        screen.changePlaylists(tick = listOf("Practice", "Encore"), untick = listOf("Gig"))
        settle()

        assertEquals(setOf(practice, encore), screen.state.shown().playlistChecklist.withAll)
        assertEquals(emptyList<String>(), songsIn(gig))
        assertEquals(listOf("Creep"), songsIn(practice))
        assertEquals(Message.PlaylistsChanged, screen.state.shown().userMessage?.message)
        // it's no longer in the playlist it was opened from, but stays open
        assertEquals("Creep", screen.state.shown().tab?.songName)
        assertNull(screen.state.shown().playlist)
    }

    @Test
    fun removingATabFromAPlaylistRemovesEveryCopyAndSaysSo() = app.scenario {
        val gig = playlistOf("Gig", "Creep", "Hallelujah")
        val creep = newPlaylistScreen(gig).state.shown().songs.first().tab
        // a playlist can have a song twice, from older versions or the website
        storeInPlaylist(gig, creep.tabId)
        assertEquals(listOf("Creep", "Hallelujah", "Creep"), songsIn(gig))
        val screen = newTabScreen(creep.tabId)
        screen.state.shown()

        screen.changePlaylists(untick = listOf("Gig"))
        settle()

        assertEquals(listOf("Hallelujah"), songsIn(gig))
        assertEquals(Message.SongsRemovedFromPlaylist to listOf("Gig"), screen.state.shown().userMessage?.let { it.message to it.formatArgs })
        assertNull(screen.state.shown().openPlaylistEntry)
    }

    @Test
    fun pickedSongsAreOnlyAddedWhereTheyAreMissing() = app.scenario {
        val gig = playlistOf("Gig", "Creep", "Hallelujah")
        val creep = newPlaylistScreen(gig).state.shown().songs.first().tab
        val practice = playlistOf("Practice")
        storeInPlaylist(practice, creep.tabId)
        val screen = newPlaylistScreen(gig)
        screen.state.shown()
        screen.pickSong(0)
        assertEquals(setOf(practice), screen.state.shown().selection.checklist.withAll)
        screen.pickSong(1)
        assertEquals(setOf(practice), screen.state.shown().selection.checklist.withSome)
        assertEquals(emptySet<Int>(), screen.state.shown().selection.checklist.withAll)

        screen.changePickedSongsPlaylists(tick = listOf("Practice"))
        settle()

        assertEquals(listOf("Creep", "Hallelujah"), songsIn(practice))
    }
}
