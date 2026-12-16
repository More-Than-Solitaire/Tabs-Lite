package com.gbros.tabslite.utilities

import android.app.UiModeManager
import android.content.Context
import android.content.pm.PackageManager
import android.content.res.Configuration
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.onFocusedBoundsChanged
import androidx.compose.runtime.Composable
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.neverEqualPolicy
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.focus.FocusDirection
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.unit.dp

/**
 * Whether the app is running on a TV (Android TV, Google TV), where it's used from across a room
 * with a remote: a D-pad, no touch, bigger text.
 */
fun Context.isTelevision(): Boolean =
    getSystemService(UiModeManager::class.java)?.currentModeType == Configuration.UI_MODE_TYPE_TELEVISION

/** Whether the device has a microphone, which most TVs don't: without one there's no tuner, and no following the chords */
fun Context.hasMicrophone(): Boolean = packageManager.hasSystemFeature(PackageManager.FEATURE_MICROPHONE)

/**
 * Whether the screens are being shown on a TV. Provided by `HomeActivity`; false elsewhere,
 * including in previews and tests unless they provide it.
 */
val LocalIsTv = compositionLocalOf { false }


/**
 * Draw a ring around whichever control inside this has focus, so it can be seen from across a room
 * which one the TV remote is on. Put it on the whole screen; dialogs are windows of their own, which
 * it doesn't reach (they have the theme's stronger focus tint).
 */
@OptIn(ExperimentalFoundationApi::class)
fun Modifier.focusRing(color: Color): Modifier = composed {
    var container by remember { mutableStateOf<LayoutCoordinates?>(null, neverEqualPolicy()) }
    // the same coordinates move as the control does, so every report has to redraw the ring
    var focused by remember { mutableStateOf<LayoutCoordinates?>(null, neverEqualPolicy()) }
    onGloballyPositioned { container = it }
        .onFocusedBoundsChanged { focused = it }
        .drawWithContent {
            drawContent()
            val around = focused?.takeIf { it.isAttached } ?: return@drawWithContent
            val bounds = container?.takeIf { it.isAttached }?.localBoundingBoxOf(around) ?: return@drawWithContent
            if (bounds.isEmpty) return@drawWithContent
            val width = 3.dp.toPx()
            // inside the control's edge, so it isn't cut off at the edge of the screen
            drawRoundRect(
                color = color,
                topLeft = bounds.topLeft.copy(x = bounds.left + width / 2, y = bounds.top + width / 2),
                size = Size(bounds.width - width, bounds.height - width),
                cornerRadius = CornerRadius(minOf(bounds.height / 2, 20.dp.toPx())),
                style = Stroke(width),
            )
        }
}

/**
 * Make a text field, or the read-only one a dropdown opens from, work with a TV remote. A text field keeps
 * the D-pad to itself, to move its cursor, so the remote may not be able to leave it; here the D-pad moves
 * on to the next control. While the on-screen keyboard is open it has the remote, so this doesn't affect
 * typing. Elsewhere than on a TV this changes nothing.
 *
 * @param onSelect What Select does: opens the dropdown, or shows the keyboard again
 */
@Composable
fun Modifier.tvFieldKeys(onSelect: () -> Unit): Modifier {
    if (!LocalIsTv.current) return this
    val focusManager = LocalFocusManager.current
    return onPreviewKeyEvent { event ->
        val direction = when (event.key) {
            Key.DirectionUp -> FocusDirection.Up
            Key.DirectionDown -> FocusDirection.Down
            Key.DirectionLeft -> FocusDirection.Left
            Key.DirectionRight -> FocusDirection.Right
            Key.DirectionCenter, Key.Enter, Key.NumPadEnter -> null
            else -> return@onPreviewKeyEvent false
        }
        if (event.type == KeyEventType.KeyDown) {
            if (direction != null) focusManager.moveFocus(direction) else if (event.nativeKeyEvent.repeatCount == 0) onSelect()
        }
        true
    }
}
