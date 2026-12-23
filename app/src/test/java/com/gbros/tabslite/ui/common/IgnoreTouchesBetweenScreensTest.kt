package com.gbros.tabslite.ui.common

import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.click
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performTouchInput
import androidx.navigation.NavHostController
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.rememberNavController
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

/** Taps while one screen gives way to another */
@RunWith(RobolectricTestRunner::class)
class IgnoreTouchesBetweenScreensTest {
    /** Shows the navigation graph */
    @get:Rule
    val compose = createComposeRule()

    @Test
    fun aTapRightAfterBackDoesntReachTheScreenBeingLeft() {
        val tapped = mutableListOf<String>()
        lateinit var nav: NavHostController
        compose.setContent {
            nav = rememberNavController()
            NavHost(
                nav,
                startDestination = "home",
                enterTransition = { fadeIn(tween(SCREEN_FADE_MS)) },
                exitTransition = { fadeOut(tween(SCREEN_FADE_MS)) },
                modifier = Modifier.testTag("screens").ignoreTouchesBetweenScreens(nav),
            ) {
                for (screen in listOf("home", "playlist")) {
                    composable(screen) { Box(Modifier.fillMaxSize().clickable { tapped += screen }) }
                }
            }
        }
        fun tap() = compose.onNodeWithTag("screens").performTouchInput { click() }
        compose.runOnIdle { nav.navigate("playlist") }
        compose.waitForIdle()
        tap()
        assertEquals(listOf("playlist"), tapped)

        compose.mainClock.autoAdvance = false
        compose.runOnUiThread { nav.popBackStack() }
        compose.mainClock.advanceTimeBy(SCREEN_FADE_MS / 2L)
        tap()
        compose.mainClock.autoAdvance = true
        compose.waitForIdle()
        assertEquals(listOf("playlist"), tapped)

        tap()
        assertEquals(listOf("playlist", "home"), tapped)
    }
}
