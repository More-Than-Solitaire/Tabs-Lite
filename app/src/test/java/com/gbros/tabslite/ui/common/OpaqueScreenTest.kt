package com.gbros.tabslite.ui.common

import androidx.activity.BackEventCompat
import androidx.activity.OnBackPressedDispatcher
import androidx.activity.compose.LocalOnBackPressedDispatcherOwner
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.graphics.toPixelMap
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.navigation.NavHostController
import androidx.navigation.compose.composable
import androidx.navigation.compose.rememberNavController
import com.gbros.tabslite.ScreenNavHost
import com.gbros.tabslite.ui.home.HomeRoute
import com.gbros.tabslite.ui.tuner.TunerRoute
import com.gbros.tabslite.ui.theme.AppTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.GraphicsMode

/** A back gesture held partway, on a screen without a background of its own */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE) // compares the colors drawn
class OpaqueScreenTest {
    /** Shows the navigation graph */
    @get:Rule
    val compose = createComposeRule()

    @Test
    fun theScreenABackGestureReturnsToDoesntShowThroughTheOneBeingLeft() {
        lateinit var nav: NavHostController
        lateinit var back: OnBackPressedDispatcher
        var background = Color.Unspecified
        compose.setContent {
            AppTheme {
                background = MaterialTheme.colorScheme.background
                back = LocalOnBackPressedDispatcherOwner.current!!.onBackPressedDispatcher
                nav = rememberNavController()
                ScreenNavHost(nav, Modifier.testTag("screens")) {
                    composable<HomeRoute> { Box(Modifier.fillMaxSize().background(Color.Red)) }
                    opaqueScreen<TunerRoute> { }
                }
            }
        }
        compose.runOnIdle { nav.navigate(TunerRoute) }
        compose.waitForIdle()

        compose.runOnUiThread {
            back.dispatchOnBackStarted(BackEventCompat(0f, 100f, 0f, BackEventCompat.EDGE_LEFT))
            back.dispatchOnBackProgressed(BackEventCompat(200f, 100f, 0.5f, BackEventCompat.EDGE_LEFT))
        }
        compose.waitForIdle()

        val screen = compose.onNodeWithTag("screens").captureToImage().toPixelMap()
        assertEquals(background.toArgb(), screen[screen.width / 2, screen.height / 2].toArgb())
        // home is there around the shrunk screen, so the gesture was partway
        assertNotEquals(background.toArgb(), screen[1, screen.height / 2].toArgb())
    }
}
