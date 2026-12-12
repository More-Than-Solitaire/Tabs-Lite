package com.gbros.tabslite.scenarios

import com.gbros.tabslite.testing.TestApp
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

/**
 * Adding songs to a playlist that's deleted while the add to playlist dialog is open (sync deletes
 * a playlist deleted on another device at any time): nothing is added and the app doesn't crash.
 *
 * On a device a failed playlist write crashed the app; here it would end the app's background
 * scope, so later playlist changes would never be saved. Each test checks that one still is.
 */
@RunWith(RobolectricTestRunner::class)
class AddToDeletedPlaylistTest {
    @get:Rule
    val app = TestApp()

    private fun TestApp.songsIn(playlistId: Int) = newPlaylistScreen(playlistId).state.shown().songs.map { it.tab.songName }

    @Test
    fun addingATabToADeletedPlaylistAddsNothing() = app.scenario {
        newHome().createPlaylist("Gig")
        val gig = newHome().state.shown().playlists.single()
        val creep = backend.addTab(songName = "Creep", artistName = "Radiohead")
        val tabScreen = newTabScreen(creep.tabId)
        tabScreen.state.shown()

        // the playlist is deleted while the dialog still offers it
        newPlaylistScreen(gig.playlistId).delete()
        settle()
        tabScreen.addToPlaylist(gig)
        settle()

        assertEquals(emptyList<String>(), newHome().state.shown().playlists.map { it.title })
        assertEquals(emptyList<String>(), songsIn(gig.playlistId))

        // the app carries on: adding to another playlist still works
        newHome().createPlaylist("Practice")
        val practice = newHome().state.shown().playlists.single()
        tabScreen.addToPlaylist(practice)
        settle()
        assertEquals(listOf("Creep"), songsIn(practice.playlistId))
    }

    @Test
    fun addingPickedSongsToADeletedPlaylistAddsNothingAndSaysNothing() = app.scenario {
        val creep = backend.addTab(songName = "Creep", artistName = "Radiohead")
        newTabScreen(creep.tabId).tapFavorite()
        settle()
        newHome().createPlaylist("Gig")
        val home = newHome()
        val gig = home.state.shown().playlists.single()
        home.pickSong("Creep")

        // deleted just before the add is saved
        newPlaylistScreen(gig.playlistId).delete()
        home.addPickedSongsTo(gig)
        settle()

        val shown = home.state.shown()
        assertEquals(emptyList<String>(), shown.playlists.map { it.title })
        // no "added to Gig" message
        assertNull(shown.userMessage)
        assertEquals(emptyList<String>(), songsIn(gig.playlistId))

        // the app carries on: adding to another playlist still works
        newHome().createPlaylist("Practice")
        val practice = home.state.shown().playlists.single()
        home.pickSong("Creep")
        home.addPickedSongsTo(practice)
        settle()
        assertEquals(listOf("Creep"), songsIn(practice.playlistId))
    }
}
