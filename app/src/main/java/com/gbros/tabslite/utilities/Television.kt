package com.gbros.tabslite.utilities

import android.app.UiModeManager
import android.content.Context
import android.content.pm.PackageManager
import android.content.res.Configuration
import android.view.View
import android.view.ViewTreeObserver
import androidx.compose.runtime.Composable
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusDirection
import androidx.compose.ui.focus.FocusEventModifierNode
import androidx.compose.ui.focus.FocusState
import androidx.compose.ui.focus.FocusTargetModifierNode
import androidx.compose.ui.focus.Focusability
import androidx.compose.ui.focus.getFocusedRect
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.ContentDrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEvent
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.KeyInputModifierNode
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.node.DelegatingNode
import androidx.compose.ui.node.DrawModifierNode
import androidx.compose.ui.node.ModifierNodeElement
import androidx.compose.ui.node.TraversableNode
import androidx.compose.ui.node.findNearestAncestor
import androidx.compose.ui.node.invalidateDraw
import androidx.compose.ui.node.requireView
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.unit.dp

/**
 * Whether the app is running on a TV (Android TV, Google TV), where it's used from across a room
 * with a remote: a D-pad, no touch, bigger text.
 */
fun Context.isTelevision(): Boolean =
    getSystemService(UiModeManager::class.java)?.currentModeType == Configuration.UI_MODE_TYPE_TELEVISION

/** Whether the device has a microphone: without one there's no tuner, and no following the chords */
fun Context.hasMicrophone(): Boolean = packageManager.hasSystemFeature(PackageManager.FEATURE_MICROPHONE)

/**
 * Whether the screens are being shown on a TV. Provided by `HomeActivity`; false elsewhere,
 * including in previews and tests unless they provide it.
 */
val LocalIsTv = compositionLocalOf { false }


/**
 * Draws a ring around whichever control inside this has focus, to show from across a room which one the TV
 * remote is on. Put it on the whole screen; it doesn't reach dialogs, which are windows of their own.
 */
fun Modifier.focusRing(color: Color): Modifier = this then FocusRingElement(color)

/** The element that creates and updates [focusRing]'s node */
private data class FocusRingElement(private val color: Color) : ModifierNodeElement<FocusRingNode>() {
    override fun create() = FocusRingNode(color)

    override fun update(node: FocusRingNode) {
        node.color = color
        node.invalidateDraw()
    }
}

/** Draws [focusRing]'s ring of [color] around the focused control inside it */
private class FocusRingNode(var color: Color) : DelegatingNode(), DrawModifierNode, KeyInputModifierNode, TraversableNode {
    override val traverseKey: Any = FocusRingNode

    /** Whether what has focus is marked with [noFocusRing] */
    var hidden = false
        set(value) {
            field = value
            invalidateDraw()
        }

    /** Asks where the focus inside is; never takes focus itself */
    private val focusTarget = delegate(FocusTargetModifierNode(Focusability.Never))
    /** Where the focused control was last seen, or null if nothing inside had focus */
    private var bounds: Rect? = null

    /**
     * Updates [bounds] before each frame: Compose doesn't report when the focused control changes or moves (as it scrolls)
     */
    private val beforeDraw = ViewTreeObserver.OnPreDrawListener {
        val focused = focusTarget.getFocusedRect()
        if (focused != bounds) {
            bounds = focused
            invalidateDraw()
        }
        true
    }
    /** The view [beforeDraw] watches, while this is attached */
    private var observedView: View? = null

    override fun onAttach() {
        observedView = requireView().also { it.viewTreeObserver.addOnPreDrawListener(beforeDraw) }
    }

    override fun onDetach() {
        observedView?.viewTreeObserver?.removeOnPreDrawListener(beforeDraw)
        observedView = null
        bounds = null
    }

    // a key on the remote may move the focus without anything else drawing a frame
    override fun onPreKeyEvent(event: KeyEvent): Boolean {
        observedView?.postInvalidateOnAnimation()
        return false
    }

    override fun onKeyEvent(event: KeyEvent): Boolean = false

    override fun ContentDrawScope.draw() {
        drawContent()
        if (hidden) return
        val bounds = bounds?.takeUnless { it.isEmpty } ?: return
        val width = 3.dp.toPx()
        // inside the control's edge, so it isn't cut off at the edge of the screen
        drawRoundRect(
            color = color,
            topLeft = Offset(bounds.left + width / 2, bounds.top + width / 2),
            size = Size(bounds.width - width, bounds.height - width),
            cornerRadius = CornerRadius(minOf(bounds.height / 2, 20.dp.toPx())),
            style = Stroke(width),
        )
    }

    companion object
}

/**
 * Don't draw the [focusRing] while the focus target after this has focus itself. For an area that takes focus so
 * the remote can scroll it, where a ring around the whole area says nothing. The controls inside it still get one.
 */
fun Modifier.noFocusRing(): Modifier = this then NoFocusRingElement

/** The element that creates [noFocusRing]'s node */
private data object NoFocusRingElement : ModifierNodeElement<NoFocusRingNode>() {
    override fun create() = NoFocusRingNode()

    override fun update(node: NoFocusRingNode) {}
}

/** Hides the nearest [focusRing] while the focus target after it has focus */
private class NoFocusRingNode : Modifier.Node(), FocusEventModifierNode {
    /** The ring this hid, or null if it hasn't */
    private var hiddenRing: FocusRingNode? = null

    override fun onFocusEvent(focusState: FocusState) {
        if (focusState.isFocused) {
            hiddenRing = (findNearestAncestor(FocusRingNode) as? FocusRingNode)?.also { it.hidden = true }
        } else {
            showRing()
        }
    }

    override fun onDetach() = showRing()

    /** Shows the ring this hid again */
    private fun showRing() {
        hiddenRing?.hidden = false
        hiddenRing = null
    }
}

/**
 * On a TV, the D-pad moves from this text field (or a dropdown's read-only one) to the next control instead of
 * moving its cursor, and Select calls [onSelect] (open the dropdown, or show the keyboard again)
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
