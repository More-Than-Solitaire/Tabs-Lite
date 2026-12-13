package com.gbros.tabslite.utilities

import android.view.View
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.ui.platform.LocalView
import java.util.WeakHashMap

/**
 * Keep the screen on while this is in the composition
 */
@Composable
fun KeepScreenOn() {
    val view = LocalView.current
    DisposableEffect(view) {
        keepScreenOnUsers[view] = (keepScreenOnUsers[view] ?: 0) + 1
        view.keepScreenOn = true

        onDispose {
            val remaining = (keepScreenOnUsers[view] ?: 1) - 1
            if (remaining > 0) {
                keepScreenOnUsers[view] = remaining
            } else {
                keepScreenOnUsers.remove(view)
                view.keepScreenOn = false
            }
        }
    }
}

/** How many composables are keeping each view's screen on, so the first to leave doesn't turn it off for the rest */
private val keepScreenOnUsers = WeakHashMap<View, Int>()
