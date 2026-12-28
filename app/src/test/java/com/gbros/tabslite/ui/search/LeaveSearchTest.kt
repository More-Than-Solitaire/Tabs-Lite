package com.gbros.tabslite.ui.search

import com.gbros.tabslite.data.search.SearchDefinition
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.navigation.NavDestination.Companion.hasRoute
import androidx.navigation.NavHostController
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.rememberNavController
import com.gbros.tabslite.leaveSearch
import com.gbros.tabslite.ui.home.HomeRoute
import com.gbros.tabslite.ui.playlist.PlaylistRoute
import com.gbros.tabslite.ui.playlist.navigateToPlaylist
import com.gbros.tabslite.utilities.SearchShortcut
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

/** Where Back goes from the results of a search */
@RunWith(RobolectricTestRunner::class)
class LeaveSearchTest {
    /** Runs the navigation host */
    @get:Rule
    val compose = createComposeRule()

    /** The controller under test, with a playlist open over Home */
    private lateinit var navController: NavHostController

    @Before
    fun openPlaylist() {
        compose.setContent {
            navController = rememberNavController()
            NavHost(navController, startDestination = HomeRoute) {
                composable<HomeRoute> {}
                composable<PlaylistRoute> {}
                composable<QuickSearchRoute> {}
                composable<SearchRoute> {}
            }
        }
        compose.runOnIdle { navController.navigateToPlaylist(1) }
    }

    @Test
    fun `leaving a search from the shortcut goes back to the screen it was used on`() {
        val playlist = compose.runOnIdle { navController.currentBackStackEntry!!.id }
        compose.runOnIdle {
            navController.navigateToQuickSearch()
            SearchShortcut.consume()
            navController.navigateToSearch(SearchDefinition("creep"))
        }
        compose.runOnIdle { navController.navigateToSearch(SearchDefinition("karma police")) }
        compose.runOnIdle { navController.leaveSearch() }
        compose.runOnIdle { assertEquals(playlist, navController.currentBackStackEntry!!.id) }
    }

    @Test
    fun `leaving any other search goes home`() {
        compose.runOnIdle { navController.navigateToSearch(SearchDefinition("creep")) }
        compose.runOnIdle { navController.leaveSearch() }
        compose.runOnIdle { assertTrue(navController.currentDestination!!.hasRoute<HomeRoute>()) }
    }
}
