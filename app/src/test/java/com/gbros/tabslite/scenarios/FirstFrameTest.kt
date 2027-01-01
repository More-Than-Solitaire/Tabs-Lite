package com.gbros.tabslite.scenarios

import com.gbros.tabslite.testing.TestApp
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

/**
 * What screens show before their data has loaded: nothing, rather than an empty list or the
 * signed out screen that flashes before the real content
 */
@RunWith(RobolectricTestRunner::class)
class FirstFrameTest {
    /** The freshly installed app this test runs on. */
    @get:Rule
    val app = TestApp()

    @Test
    fun homeNeverSaysThereAreNoFavoritesWhileTheyLoad() = app.scenario {
        val tab = backend.addTab(songName = "Creep", artistName = "Radiohead")
        newTabScreen(tab.tabId).onFavoriteButtonClick()
        settle()

        val home = newHome()

        assertTrue("Favorites loads before showing anything", home.statesShown.first().favorites.isLoading)
        assertTrue("the screen never said there were no favorites", home.statesShown.none { it.favorites.isEmpty })
        assertEquals(listOf("Creep"), home.state.shown().favorites.songs.map { it.tab.songName })
    }

    @Test
    fun homeSaysThereAreNoFavoritesOnceTheyveLoaded() = app.scenario {
        val home = newHome()

        val state = home.state.shown()
        assertFalse(state.favorites.isLoading)
        assertTrue(state.favorites.isEmpty)
    }

    @Test
    fun aPlaylistNeverSaysItsEmptyWhileItsSongsLoad() = app.scenario {
        newHome().createPlaylist("Gig")
        val playlist = newHome().state.shown().playlists.single()
        val tab = backend.addTab(songName = "Creep", artistName = "Radiohead")
        newTabScreen(tab.tabId).addToPlaylist(playlist)
        settle()

        val screen = newPlaylistScreen(playlist.playlistId)

        assertTrue("the playlist loads before showing anything", screen.statesShown.first().isLoading)
        assertTrue("the screen never said the playlist is empty", screen.statesShown.none { it.isEmpty })
        assertEquals(listOf("Creep"), screen.state.shown().songs.map { it.tab.songName })
    }

    @Test
    fun anEmptyPlaylistSaysSoOnceItsLoaded() = app.scenario {
        newHome().createPlaylist("Gig")
        val playlist = newHome().state.shown().playlists.single()

        assertTrue(newPlaylistScreen(playlist.playlistId).state.shown().isEmpty)
    }

    @Test
    fun aSignedInUserNeverSeesTheSignInPrompt() = app.scenario {
        signIn("player")

        val screen = newAccountScreen()

        assertTrue("the screen never showed the signed out screen", screen.statesShown.all { it.isSignedIn })
        assertTrue(screen.state.shown().isSignedIn)
    }

    @Test
    fun theShareDialogOfYourOwnTabNeverOffersToLeaveItOrSaysInvitingNeedsPro() = app.scenario {
        signInWithPro("alice")
        val tab = backend.addPrivateTab(songName = "Secret Song", author = "alice")
        newTabScreen(tab.tabId).state.shown()

        val share = newTabShareDialog(tab.tabId)

        val first = share.statesShown.first()
        assertFalse("neither view shows before the tab loads", first.showsPeople || first.showsLeave)
        assertTrue(share.statesShown.none { it.showsLeave || (!it.isPro && !it.isCheckingPro) })
        assertTrue(share.state.shown().run { showsPeople && isPro })
    }

    @Test
    fun theShareDialogOfATabThatNeverLoadsOffersNeitherView() = app.scenario {
        signInWithPro("alice")

        assertTrue(newTabShareDialog("missing").state.shown().run { !showsPeople && !showsLeave && isCheckingPro })
    }

    @Test
    fun sharingNeverSaysItNeedsProWhileTheAccountsProLoads() = app.scenario {
        newHome().createPlaylist("Gig")
        val playlist = newHome().state.shown().playlists.single()
        signInWithPro("alice")
        val tab = backend.addPrivateTab(songName = "Secret Song", author = "alice")
        newTabScreen(tab.tabId).state.shown()

        // each screen opens before the restored session's entitlement has loaded
        accountServer.entitlementDelayMs = 60_000
        signIn(null)
        accountServer.signInAs("alice")
        val tabShare = newTabShareDialog(tab.tabId)
        signIn(null)
        accountServer.signInAs("alice")
        val playlistScreen = newPlaylistScreen(playlist.playlistId)

        assertTrue(tabShare.statesShown.any { it.isAuthor == true && it.isCheckingPro && !it.isPro })
        assertTrue(tabShare.statesShown.takeWhile { !it.isPro }.all { it.isCheckingPro })
        assertTrue(playlistScreen.statesShown.any { !it.isLoading && it.isCheckingPro && !it.isPlus })
        assertTrue(playlistScreen.statesShown.takeWhile { !it.isPlus }.all { it.isCheckingPro })
        assertTrue(playlistScreen.state.shown().run { isPlus && !isCheckingPro })
    }

    @Test
    fun aProUserIsShownAsProFromTheStart() = app.scenario {
        signInWithPro("player")

        val screen = newAccountScreen()

        assertTrue(screen.statesShown.all { it.isSignedIn && it.isPlus })
    }
}
