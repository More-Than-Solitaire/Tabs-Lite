package com.gbros.tabslite.utilities

import android.view.Window
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.ui.platform.LocalView
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import java.util.WeakHashMap

/** How many [HideSystemBars] are hiding each window's bars. Going from tab to tab, the new screen hides them before the old one is gone. */
private val hidersByWindow = WeakHashMap<Window, Int>()

/**
 * Hide the status and navigation bars while [hidden] is true and this is in the composition. A
 * swipe in from the edge of the screen shows them for a moment.
 */
@Composable
fun HideSystemBars(hidden: Boolean) {
    val view = LocalView.current
    DisposableEffect(view, hidden) {
        val window = view.context.findActivity()?.window
        if (!hidden || window == null) return@DisposableEffect onDispose { }

        val controller = WindowCompat.getInsetsController(window, view)
        controller.systemBarsBehavior = WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
        controller.hide(WindowInsetsCompat.Type.systemBars())
        hidersByWindow[window] = (hidersByWindow[window] ?: 0) + 1

        onDispose {
            val hidersLeft = (hidersByWindow[window] ?: 1) - 1
            hidersByWindow[window] = hidersLeft
            if (hidersLeft == 0) {
                controller.show(WindowInsetsCompat.Type.systemBars())
                controller.systemBarsBehavior = WindowInsetsControllerCompat.BEHAVIOR_DEFAULT
            }
        }
    }
}
