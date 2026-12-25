package com.gbros.tabslite.ui.tab

import androidx.compose.foundation.gestures.scrollBy
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.platform.LocalDensity
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.isActive

/** Scrolls the tab at a set speed for as long as it's on screen: a step every [delayMs], or not at all while that's null */
@Composable
internal fun TimedAutoscroll(scrollState: LazyListState, delayMs: Float?) {
    // read the latest speed each frame, so moving the slider doesn't restart the scrolling
    val autoscrollDelay by rememberUpdatedState(delayMs)
    val density = LocalDensity.current.density
    LaunchedEffect(density) {
        // scroll by the time since the last frame, so the speed doesn't depend on the refresh rate
        val pacer = AutoscrollPacer(pxPerReferencePx = density / AUTOSCROLL_REFERENCE_PX_PER_DP)
        /** Whether it can move now: not with the slider at the bottom, while the user scrolls, or at the end (it carries on if they scroll back up) */
        fun canScroll() = autoscrollDelay != null && !scrollState.isScrollInProgress && scrollState.canScrollForward
        while (isActive) {
            if (!canScroll()) {
                // asking for frames while held would keep the display busy for nothing
                snapshotFlow { canScroll() }.first { it }
                pacer.reset()
            }
            val frameTimeNanos = withFrameNanos { it }
            // checked again: the user may have started scrolling during the frame, and scrollBy would then throw
            val delay = autoscrollDelay
            if (delay == null || !canScroll()) continue
            val px = pacer.pixelsFor(frameTimeNanos, delay)
            if (px > 0) scrollState.scrollBy(px.toFloat())
        }
    }
}
