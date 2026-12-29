package com.gbros.tabslite.ui.tab

import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.gestures.animateScrollBy
import androidx.compose.foundation.lazy.LazyListLayoutInfo
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.remember
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.snapshotFlow
import com.gbros.tabslite.data.cast.CastReceiver
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.launch
import kotlin.math.roundToInt

/** How the tab screen on a TV is controlled by a phone */
class TvRemote internal constructor(
    /** Carries out the phone's commands, and tells it what the screen shows */
    internal val control: TvTabRemote,
    /** Scrolls the tab as the phone asks */
    internal val scroller: TvListScroller,
    /** Whether a phone is casting to this TV now, so its remote shows what the TV leaves out (rating the tab) */
    val phoneConnected: StateFlow<Boolean>,
)

/** How long the TV takes to scroll where the phone asked: short, so the phone's paging feels immediate */
private const val REMOTE_SCROLL_MS = 50

/** Scrolls the tab in [scrollState] as the phone asks, in [scope], which needs the composition's frame clock */
internal class TvListScroller(private val scrollState: LazyListState, private val scope: CoroutineScope) : TvTabScroller {
    /** How tall a line of the tab is, set by [TvRemoteEffects] */
    var lineHeightPx = 0f

    /** The list item the tab's content starts at, set by [TvRemoteEffects] */
    var firstBlockItemIndex = 0

    /** How far is still to scroll: pages asked for while one is still scrolling add to it, rather than cutting it short */
    private var pendingPx = 0f

    /** Scrolls [pendingPx] */
    private var paging: Job? = null

    /** Scrolls to the place last asked for */
    private var seeking: Job? = null

    override fun scrollBy(pages: Float, lines: Int) {
        pendingPx += pages * scrollState.layoutInfo.viewportSize.height + lines * lineHeightPx
        if (paging?.isActive == true) return
        paging = scope.launch {
            try {
                while (pendingPx != 0f) {
                    val px = pendingPx
                    pendingPx = 0f
                    scrollState.animateScrollBy(px, tween(REMOTE_SCROLL_MS, easing = LinearEasing))
                }
            } finally {
                // a seek or the TV's own remote took over, and the pages left would land somewhere else now
                pendingPx = 0f
            }
        }
    }

    override fun seekTo(percent: Float, position: Float?) {
        // the newest seek wins: the phone sends them while its user scrolls
        seeking?.cancel()
        seeking = scope.launch {
            if (position == null) {
                scrollState.animateScrollToItem(itemForProgress(percent, scrollState.layoutInfo.totalItemsCount))
            } else {
                scrollToPosition(scrollState, position, firstBlockItemIndex)
            }
        }
    }
}

/**
 * Tells [remote] what it needs to scroll [scrollState] ([lineHeightPx] per line; content blocks start at the item
 * [firstBlockItemIndex]), and where that is
 */
@Composable
internal fun TvRemoteEffects(remote: TvRemote, scrollState: LazyListState, lineHeightPx: Float, firstBlockItemIndex: Int) {
    val firstBlock by rememberUpdatedState(firstBlockItemIndex)
    SideEffect {
        remote.scroller.lineHeightPx = lineHeightPx
        remote.scroller.firstBlockItemIndex = firstBlockItemIndex
    }
    LaunchedEffect(remote, scrollState) {
        snapshotFlow {
            val layout = scrollState.layoutInfo
            val progress = scrollProgress(
                firstVisibleIndex = scrollState.firstVisibleItemIndex,
                lastVisibleIndex = layout.visibleItemsInfo.lastOrNull()?.index ?: 0,
                totalItems = layout.totalItemsCount,
            )
            val position = contentPosition(layout.shownItems(), atPx = 0, firstBlockItemIndex = firstBlock)
            // a hundredth of the tab is plenty for a progress bar, and of a block for the phone to follow
            Pair((progress * 100).roundToInt() / 100f, position?.let { (it * 100).roundToInt() / 100f })
        }
            .distinctUntilChanged()
            .collect { (progress, position) -> if (position == null) remote.control.onScrolled(progress) else remote.control.onScrolled(progress, position) }
    }
}

/** The items [LazyListLayoutInfo] shows, with their offsets from the top of the view */
internal fun LazyListLayoutInfo.shownItems(): List<ShownItem> =
    visibleItemsInfo.map { ShownItem(it.index, it.offset - viewportStartOffset, it.size) }

/** Scrolls quickly to the content [position], first to its item if it isn't shown */
private suspend fun scrollToPosition(scrollState: LazyListState, position: Float, firstBlockItemIndex: Int) {
    var delta = scrollDeltaToPosition(position, scrollState.layoutInfo.shownItems(), 0, firstBlockItemIndex)
    if (delta == null) {
        scrollState.scrollToItem(itemIndexForPosition(position, firstBlockItemIndex))
        delta = scrollDeltaToPosition(position, scrollState.layoutInfo.shownItems(), 0, firstBlockItemIndex) ?: return
    }
    scrollState.animateScrollBy(delta, tween(REMOTE_SCROLL_MS, easing = LinearEasing))
}

/**
 * Lets the phone control [viewModel]'s tab on this TV ([tabId], whether or not it loads), shown in [scrollState], and
 * tells it what the screen shows; pass the result to the [TabScreen].
 */
@Composable
internal fun rememberTvRemote(receiver: CastReceiver, tabId: String?, viewModel: TabViewModel, scrollState: LazyListState): TvRemote {
    val scope = rememberCoroutineScope()
    // the scroll positions go straight to it: reading them in composition would redraw the whole tab screen as it scrolls
    val tvRemote = remember(receiver, tabId, viewModel, scrollState) {
        val scroller = TvListScroller(scrollState, scope)
        TvRemote(TvTabRemote(receiver, tabId, viewModel, scroller, scope), scroller, receiver.phoneConnected)
    }
    DisposableEffect(tvRemote) { onDispose { tvRemote.control.close() } }
    return tvRemote
}
