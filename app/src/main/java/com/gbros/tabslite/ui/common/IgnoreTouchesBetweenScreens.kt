package com.gbros.tabslite.ui.common

import android.os.SystemClock
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.navigation.NavController

/** How long a screen takes to fade in over the one before, in ms */
const val SCREEN_FADE_MS = 200

/** The longest touches are ignored for, in ms: if a transition never ended, the app would stop answering otherwise */
private const val MAX_IGNORED_MS = 1_000L

/**
 * Ignores touches that start while one screen of [navController] gives way to another. The screen being left is still
 * on top then, so a tap meant for the new screen would open something on the old one.
 */
fun Modifier.ignoreTouchesBetweenScreens(navController: NavController): Modifier = pointerInput(navController) {
    awaitPointerEventScope {
        var betweenSince: Long? = null
        while (true) {
            val event = awaitPointerEvent(PointerEventPass.Initial)
            if (navController.visibleEntries.value.size < 2) {
                betweenSince = null
                continue
            }
            val now = SystemClock.uptimeMillis()
            val since = betweenSince ?: now.also { betweenSince = it }
            if (now - since < MAX_IGNORED_MS) event.changes.forEach { it.consume() }
        }
    }
}
