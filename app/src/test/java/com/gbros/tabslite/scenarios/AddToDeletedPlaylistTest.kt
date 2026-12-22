package com.gbros.tabslite.scenarios

import com.gbros.tabslite.ui.common.Message
import com.gbros.tabslite.testing.TestApp
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

/**
 * Adding songs to a playlist deleted while the add to playlist dialog is open: nothing is added,
 * and each test checks that a later playlist change is still saved.
 */
@RunWith(RobolectricTestRunner::class)
class AddToDeletedPlaylistTest {
    /** The freshly installed app this test runs on. */
    @get:Rule
    val app = TestApp()

    /** The song names the playlist screen shows for [playlistId], in order. */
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

        assertEquals(Message.AddToPlaylistFailed to listOf("Gig"), tabScreen.state.shown().userMessage?.let { it.message to it.formatArgs })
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
