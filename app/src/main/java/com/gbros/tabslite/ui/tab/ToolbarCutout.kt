package com.gbros.tabslite.ui.tab

import android.graphics.Rect
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.displayCutout
import androidx.compose.runtime.Composable
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.coerceAtLeast
import androidx.compose.ui.unit.dp
import androidx.core.view.ViewCompat

/** The height of a small Material top app bar, which a cutout beside its buttons has to fit in */
private val TOOLBAR_HEIGHT = 64.dp
/** The width each of the toolbar's icon buttons takes */
private val TOOLBAR_BUTTON_WIDTH = 48.dp
/** The room between the toolbar's end and its last button */
private val TOOLBAR_END_PADDING = 4.dp
/** The room the Back button takes at the toolbar's start */
private val TOOLBAR_BACK_WIDTH = 52.dp

/** Where the toolbar's buttons leave room for the camera: [width] is left empty before the last [buttonsAfter] buttons */
internal data class ToolbarGap(val buttonsAfter: Int, val width: Dp)

/**
 * The gap that keeps [buttonCount] buttons clear of a cutout reaching from [cutoutNear] to [cutoutFar] from the end of a
 * toolbar [toolbarWidth] wide, or null if they and the Back button don't fit beside it
 */
internal fun toolbarGap(buttonCount: Int, toolbarWidth: Dp, cutoutNear: Dp, cutoutFar: Dp): ToolbarGap? {
    val startOfButtons = toolbarWidth - TOOLBAR_BACK_WIDTH
    if (cutoutFar > startOfButtons) return null
    val buttonsAfter = ((cutoutNear - TOOLBAR_END_PADDING) / TOOLBAR_BUTTON_WIDTH).toInt().coerceIn(0, buttonCount)
    if (buttonsAfter == buttonCount) return ToolbarGap(buttonsAfter, 0.dp)
    if (cutoutFar + TOOLBAR_BUTTON_WIDTH * (buttonCount - buttonsAfter) > startOfButtons) return null
    return ToolbarGap(buttonsAfter, (cutoutFar - TOOLBAR_END_PADDING - TOOLBAR_BUTTON_WIDTH * buttonsAfter).coerceAtLeast(0.dp))
}

/**
 * The gap for a toolbar at the top of the screen, from [toolbarLeft] to [toolbarRight] (pixels in the window), or null if it
 * has to stay below the screen's cutouts
 */
@Composable
internal fun rememberToolbarGap(buttonCount: Int, toolbarLeft: Float, toolbarRight: Float): ToolbarGap? {
    val density = LocalDensity.current
    // read so that this runs again when the cutout moves, as the view's insets aren't observed
    if (WindowInsets.displayCutout.getTop(density) == 0) return ToolbarGap(buttonCount, 0.dp)
    val cutouts: List<Rect> = ViewCompat.getRootWindowInsets(LocalView.current)?.displayCutout?.boundingRects.orEmpty()
        .filter { it.top == 0 && it.right > toolbarLeft && it.left < toolbarRight }
    if (cutouts.isEmpty()) return ToolbarGap(buttonCount, 0.dp)
    val left = cutouts.minOf { it.left }
    val right = cutouts.maxOf { it.right }
    val ltr = LocalLayoutDirection.current == LayoutDirection.Ltr
    return with(density) {
        if (cutouts.maxOf { it.bottom }.toDp() > TOOLBAR_HEIGHT) null
        else toolbarGap(
            buttonCount = buttonCount,
            toolbarWidth = (toolbarRight - toolbarLeft).toDp(),
            cutoutNear = (if (ltr) toolbarRight - right else left - toolbarLeft).toDp(),
            cutoutFar = (if (ltr) toolbarRight - left else right - toolbarLeft).toDp(),
        )
    }
}
