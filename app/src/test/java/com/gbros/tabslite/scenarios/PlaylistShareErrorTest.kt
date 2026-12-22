package com.gbros.tabslite.scenarios

import com.gbros.tabslite.testing.TestApp
import com.gbros.tabslite.ui.common.Message
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

/**
 * When a playlist can't be shared, the screen says why with a message it shows in the user's language
 */
@RunWith(RobolectricTestRunner::class)
class PlaylistShareErrorTest {
    /** The freshly installed app this test runs on. */
    @get:Rule
    val app = TestApp()

    @Test
    fun sharingWithoutProSaysItNeedsPro() = app.scenario {
        signIn("free-user")
        newHome().createPlaylist("Road trip")
        val playlist = newHome().state.shown().playlists.single { it.title == "Road trip" }
        val screen = newPlaylistScreen(playlist.playlistId)
        screen.state.shown()

        screen.share()

        assertEquals(Message.PlaylistShareProNeeded, screen.state.shown().shareError)
        assertNull(screen.state.shown().shareLink)
    }

    @Test
    fun sharingAPlaylistDeletedMeanwhileSaysItFailed() = app.scenario {
        signInWithPro("pro-user")
        newHome().createPlaylist("Road trip")
        val playlist = newHome().state.shown().playlists.single { it.title == "Road trip" }
        val screen = newPlaylistScreen(playlist.playlistId)
        screen.state.shown()
        remotePlaylists.deleteOnAnotherDevice("pro-user", "Road trip")
        settle()

        screen.share()

        assertEquals(Message.PlaylistShareFailed, screen.state.shown().shareError)
        assertEquals(false, screen.state.shown().isUpdatingShare)
    }

    @Test
    fun sharingSignedOutSaysToSignIn() = app.scenario {
        signIn(null)
        newHome().createPlaylist("Road trip")
        val playlist = newHome().state.shown().playlists.single { it.title == "Road trip" }
        val screen = newPlaylistScreen(playlist.playlistId)
        screen.state.shown()

        screen.share()

        assertEquals(Message.PlaylistShareSignInNeeded, screen.state.shown().shareError)
    }
}
