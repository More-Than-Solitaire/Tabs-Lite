package com.gbros.tabslite.ui.tab

import com.gbros.tabslite.data.search.SearchDefinition
import com.gbros.tabslite.ui.common.TabPlace
import androidx.activity.BackEventCompat
import androidx.activity.OnBackPressedDispatcher
import androidx.activity.compose.LocalOnBackPressedDispatcherOwner
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.navigation.NavDestination.Companion.hasRoute
import androidx.navigation.NavHostController
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.rememberNavController
import androidx.navigation.toRoute
import com.gbros.tabslite.ScreenNavHost
import com.gbros.tabslite.ui.home.HomeRoute
import com.gbros.tabslite.ui.playlist.PlaylistRoute
import com.gbros.tabslite.ui.playlist.navigateToPlaylist
import com.gbros.tabslite.ui.search.ArtistSongsRoute
import com.gbros.tabslite.ui.search.SearchRoute
import com.gbros.tabslite.ui.search.navigateToArtistSongs
import com.gbros.tabslite.ui.search.navigateToSearch
import com.gbros.tabslite.utilities.UsageMetrics.TabSource
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

/**
 * Opening a playlist song or another version replaces only the screen showing a tab, so Back
 * still returns to everything opened before it
 */
@RunWith(RobolectricTestRunner::class)
class TabNavigationTest {
    /** Shows the navigation graph */
    @get:Rule
    val compose = createComposeRule()

    /** The navigation controller, set by [start] */
    private lateinit var nav: NavHostController

    /** Sends the system's Back, set by [startOnTab] */
    private lateinit var back: OnBackPressedDispatcher

    /** Shows a graph of empty home, playlist, search, artist, tab and playlist entry screens, on home */
    private fun start() {
        compose.setContent {
            nav = rememberNavController()
            NavHost(nav, startDestination = HomeRoute) {
                composable<HomeRoute> { }
                composable<PlaylistRoute> { }
                composable<SearchRoute> { }
                composable<ArtistSongsRoute> { }
                composable<TabRoute> { }
                composable<PlaylistEntryRoute> { }
            }
        }
        compose.waitForIdle()
    }

    /** Runs [navigate] on the controller and waits until it's done */
    private fun go(navigate: NavHostController.() -> Unit) {
        compose.runOnIdle { nav.navigate() }
        compose.waitForIdle()
    }

    /** The screens Back goes through, from the current one down */
    private fun backStack(): List<String> = nav.currentBackStack.value.mapNotNull { entry ->
        val destination = entry.destination
        when {
            destination.hasRoute<HomeRoute>() -> "home"
            destination.hasRoute<PlaylistRoute>() -> "playlist"
            destination.hasRoute<SearchRoute>() -> "search"
            destination.hasRoute<ArtistSongsRoute>() -> "artist"
            destination.hasRoute<TabRoute>() -> "tab"
            destination.hasRoute<PlaylistEntryRoute>() -> "entry"
            else -> null
        }
    }.reversed()

    /** Shows the app's own NavHost with a tab open over home */
    private fun startOnTab() {
        compose.setContent {
            back = LocalOnBackPressedDispatcherOwner.current!!.onBackPressedDispatcher
            nav = rememberNavController()
            ScreenNavHost(nav) {
                composable<HomeRoute> { Box(Modifier.fillMaxSize().testTag("home")) }
                composable<TabRoute> { Box(Modifier.fillMaxSize().testTag("tab")) }
            }
        }
        go { navigateToTab("t1", TabSource.SEARCH) }
    }

    /** Fails unless home is in its place at full size, and the tab at full size partly off its side */
    private fun assertTabSlidingOffHome() {
        val home = compose.onNodeWithTag("home").fetchSemanticsNode()
        val tab = compose.onNodeWithTag("tab").fetchSemanticsNode()
        assertEquals(0f, home.positionInRoot.x)
        assertTrue(tab.positionInRoot.x > 0f)
        // a shrunk screen keeps its size but not its bounds
        assertEquals(home.boundsInRoot.height, tab.boundsInRoot.height)
    }

    @Test
    fun theBackArrowSlidesATabOffTheScreenUnderIt() {
        startOnTab()

        compose.mainClock.autoAdvance = false
        compose.runOnUiThread { nav.popBackStack() }
        compose.mainClock.advanceTimeBy(150)

        assertTabSlidingOffHome()
    }

    @Test
    fun theSystemsBackSlidesATabOffTheScreenUnderItToo() {
        startOnTab()

        compose.runOnUiThread {
            back.dispatchOnBackStarted(BackEventCompat(0f, 100f, 0f, BackEventCompat.EDGE_LEFT))
            back.dispatchOnBackProgressed(BackEventCompat(200f, 100f, 0.5f, BackEventCompat.EDGE_LEFT))
        }
        compose.waitForIdle()
        assertTabSlidingOffHome()

        compose.runOnUiThread { back.onBackPressed() }
        compose.waitForIdle()
        assertEquals(listOf("home"), backStack())
    }

    @Test
    fun aPlaylistSongOpenedFromSearchKeepsTheScreensOpenedSinceTheLastOne() {
        start()
        go { navigateToPlaylist(1) }
        go { navigateToPlaylistEntry(10, TabSource.PLAYLIST) }
        go { navigateToArtistSongs("a1", "Oasis") }
        go { navigateToSearch(SearchDefinition("wonderwall")) }
        go { navigateToPlaylistEntry(11, TabSource.SEARCH) }

        assertEquals(listOf("entry", "search", "artist", "entry", "playlist", "home"), backStack())
    }

    @Test
    fun movingThroughAPlaylistReplacesTheSongShown() {
        start()
        go { navigateToPlaylist(1) }
        go { navigateToPlaylistEntry(10, TabSource.PLAYLIST) }
        go { navigateToPlaylistEntry(11, TabSource.PLAYLIST_NAVIGATION) }
        go { navigateToPlaylistEntry(12, TabSource.PLAYLIST_NAVIGATION) }

        assertEquals(listOf("entry", "playlist", "home"), backStack())
        assertEquals(12, nav.currentBackStackEntry!!.toRoute<PlaylistEntryRoute>().entryId)
    }

    @Test
    fun anotherVersionKeepsTheScreensOpenedSinceTheLastTab() {
        start()
        go { navigateToTab("t1", TabSource.SEARCH) }
        go { navigateToArtistSongs("a1", "Oasis") }
        go { navigateToPlaylist(1) }
        go { navigateToPlaylistEntry(10, TabSource.PLAYLIST) }
        // another version of the playlist's song: Back returns to the playlist entry
        go { swapToTab("t2") }
        assertEquals(listOf("tab", "entry", "playlist", "artist", "tab", "home"), backStack())

        // and another again replaces only that version
        go { swapToTab("t3") }
        assertEquals(listOf("tab", "entry", "playlist", "artist", "tab", "home"), backStack())
        assertEquals("t3", nav.currentBackStackEntry!!.toRoute<TabRoute>().tabId)
    }

    @Test
    fun aTabAddedToAPlaylistGoesOnAtTheSamePlace() {
        start()
        go { navigateToTab("t1", TabSource.SEARCH) }
        go { swapToPlaylistEntry(7, TabPlace(item = 5, offsetPx = 40, autoscrolling = true)) }

        assertEquals(listOf("entry", "home"), backStack())
        val route = nav.currentBackStackEntry!!.toRoute<PlaylistEntryRoute>()
        assertEquals(7, route.entryId)
        assertEquals(TabPlace(item = 5, offsetPx = 40, autoscrolling = true), route.place)
    }
}
