package com.gbros.tabslite.utilities

import android.content.Context
import android.os.Build
import android.view.Window
import android.view.WindowInsets
import android.view.WindowInsetsAnimation
import android.widget.FrameLayout
import androidx.annotation.RequiresApi
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.IntState
import androidx.compose.runtime.MutableIntState
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.window.DialogWindowProvider
import androidx.core.graphics.Insets
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import java.util.WeakHashMap

/** How many [HideSystemBars] are hiding each window's bars. Going from tab to tab, the new screen hides them before the old one is gone. */
private val hidersByWindow = WeakHashMap<Window, MutableIntState>()

/** How many [HideSystemBars] are hiding this window's bars now */
private fun Window.barHiders(): MutableIntState = hidersByWindow.getOrPut(this) { mutableIntStateOf(0) }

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

        val hiders = window.barHiders()
        hiders.intValue++
        window.setSystemBarsHidden(true)

        onDispose {
            hiders.intValue--
            if (hiders.intValue == 0) window.setSystemBarsHidden(false)
        }
    }
}

/**
 * In a sheet or dialog that fills the screen: keeps the bars hidden while [HideSystemBars] hides them on the screen under it.
 * Such a window has the bars to itself, so opening it would bring them back.
 */
@Composable
fun KeepSystemBarsHidden() {
    val view = LocalView.current
    val window = (view.parent as? DialogWindowProvider)?.window ?: return
    val hiders: IntState? = remember(view) { view.context.findActivity()?.window?.barHiders() }
    val hidden = (hiders?.intValue ?: 0) > 0
    // nothing to undo when it closes: showing the bars then would flash them as the sheet goes
    DisposableEffect(window, hidden) {
        window.setSystemBarsHidden(hidden)
        onDispose { }
    }
}

/** Hides this window's status and navigation bars, or shows them again */
private fun Window.setSystemBarsHidden(hidden: Boolean) {
    val controller = WindowCompat.getInsetsController(this, decorView)
    if (hidden) {
        controller.systemBarsBehavior = WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
        controller.hide(WindowInsetsCompat.Type.systemBars())
    } else {
        controller.show(WindowInsetsCompat.Type.systemBars())
        controller.systemBarsBehavior = WindowInsetsControllerCompat.BEHAVIOR_DEFAULT
    }
}

/**
 * Lays its content out as if the system bars were showing while [HideSystemBars] hides them, so nothing moves as they come
 * and go: not the tab as autoscroll starts, nor the screen Back returns to. A screen that wants their room takes it itself.
 */
class SteadySystemBarsLayout(context: Context) : FrameLayout(context) {
    /** Whether the app ever hid the bars; until then a device that hides them by itself has its own insets */
    private var hasHiddenBars = false

    override fun dispatchApplyWindowInsets(insets: WindowInsets): WindowInsets =
        super.dispatchApplyWindowInsets(insets.withBars())

    @RequiresApi(Build.VERSION_CODES.R)
    override fun dispatchWindowInsetsAnimationProgress(insets: WindowInsets, runningAnimations: List<WindowInsetsAnimation>): WindowInsets =
        super.dispatchWindowInsetsAnimationProgress(insets.withBars(), runningAnimations)

    /** These insets, with those of the bars as they are when showing if the app hides them */
    private fun WindowInsets.withBars(): WindowInsets {
        // still once they're shown again, as they slide back in over the next frames
        if (!hasHiddenBars) hasHiddenBars = (context.findActivity()?.window?.let { hidersByWindow[it] }?.intValue ?: 0) > 0
        return if (hasHiddenBars) insetsWithBarsShowing(this) else this
    }
}

/** [insets] with those of the system bars and their gestures as they are when the bars are showing; the keyboard's and cutout's are kept */
internal fun insetsWithBarsShowing(insets: WindowInsets): WindowInsets {
    val compat = WindowInsetsCompat.toWindowInsetsCompat(insets)
    val builder = WindowInsetsCompat.Builder(compat)
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
        for (type in BAR_INSET_TYPES) builder.setInsets(type, compat.getInsetsIgnoringVisibility(type))
    } else {
        // there the bars and the keyboard are one set of insets, which setting the bars' alone would take the keyboard out of
        @Suppress("DEPRECATION")
        builder.setSystemWindowInsets(Insets.max(compat.systemWindowInsets, compat.stableInsets))
    }
    return builder.build().toWindowInsets() ?: insets
}

/** The kinds of insets that change as the system bars hide */
private val BAR_INSET_TYPES = listOf(
    WindowInsetsCompat.Type.statusBars(),
    WindowInsetsCompat.Type.navigationBars(),
    WindowInsetsCompat.Type.tappableElement(),
    WindowInsetsCompat.Type.systemGestures(),
    WindowInsetsCompat.Type.mandatorySystemGestures(),
)
