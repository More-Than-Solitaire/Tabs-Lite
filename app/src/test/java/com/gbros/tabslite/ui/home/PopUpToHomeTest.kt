package com.gbros.tabslite.ui.home

import androidx.compose.ui.test.junit4.createComposeRule
import androidx.navigation.NavHostController
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.rememberNavController
import com.gbros.tabslite.ui.playlist.PlaylistRoute
import com.gbros.tabslite.ui.playlist.navigateToPlaylist
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

/** Going home from Home and from a screen opened over it */
@RunWith(RobolectricTestRunner::class)
class PopUpToHomeTest {
    /** Runs the navigation host */
    @get:Rule
    val compose = createComposeRule()

    /** The controller under test, starting on Home */
    private lateinit var navController: NavHostController

    @Before
    fun openHome() {
        compose.setContent {
            navController = rememberNavController()
            NavHost(navController, startDestination = HomeRoute) {
                composable<HomeRoute> {}
                composable<PlaylistRoute> {}
            }
        }
    }

    @Test
    fun `going home from another screen returns to the same home screen`() = assertSameHomeAfter {
        navController.navigateToPlaylist(1)
    }

    @Test
    fun `going home from home doesn't open a second home screen`() = assertSameHomeAfter {}

    /** Fails unless going home after [open] ends on the home screen the app started with, and nothing under it */
    private fun assertSameHomeAfter(open: () -> Unit) {
        val home = compose.runOnIdle { navController.currentBackStackEntry!!.id }
        compose.runOnIdle(open)
        compose.runOnIdle { navController.popUpToHome() }
        compose.runOnIdle {
            assertEquals(home, navController.currentBackStackEntry!!.id)
            assertNull(navController.previousBackStackEntry)
        }
    }
}
