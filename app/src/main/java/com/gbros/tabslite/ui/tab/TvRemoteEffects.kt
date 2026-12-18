package com.gbros.tabslite.ui.tab

import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.gestures.animateScrollBy
import androidx.compose.foundation.lazy.LazyListLayoutInfo
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.remember
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.snapshotFlow
import com.gbros.tabslite.data.cast.CastCommand
import com.gbros.tabslite.data.cast.CastReceiver
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.launch
import kotlin.math.roundToInt

/** How the tab screen on a TV is controlled by a phone */
class TvRemote(
    /** The phone's commands; [TvRemoteEffects] carries out the scrolling ones */
    val commands: Flow<CastCommand>,
    /** Called with how far through the tab the screen is scrolled, 0 to 1, and its content position ([contentPosition]) */
    val onScroll: (progress: Float, position: Float?) -> Unit,
    /** Whether a phone is casting to this TV now, so its remote shows what the TV leaves out (rating the tab) */
    val phoneConnected: StateFlow<Boolean> = MutableStateFlow(false),
)

/** How long the TV takes to scroll where the phone asked: short, so the phone's paging feels immediate */
private const val REMOTE_SCROLL_MS = 50

/**
 * Scrolls [scrollState] as the phone asks ([lineHeightPx] per line; content blocks start at the item
 * [firstBlockItemIndex]), and reports where it is
 */
@Composable
internal fun TvRemoteEffects(remote: TvRemote, scrollState: LazyListState, lineHeightPx: Float, firstBlockItemIndex: Int) {
    val lineHeight by rememberUpdatedState(lineHeightPx)
    val firstBlock by rememberUpdatedState(firstBlockItemIndex)
    LaunchedEffect(remote, scrollState) {
        // pages asked for while one is still scrolling add to it, rather than cutting it short
        var pendingPx = 0f
        var paging: Job? = null
        var seeking: Job? = null
        remote.commands.collect { command ->
            when (command) {
                is CastCommand.ScrollBy -> {
                    pendingPx += command.pages * scrollState.layoutInfo.viewportSize.height + command.lines * lineHeight
                    if (paging?.isActive != true) paging = launch {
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
                is CastCommand.SeekTo -> {
                    // the newest seek wins: the phone sends them while its user scrolls
                    seeking?.cancel()
                    seeking = launch {
                        val position = command.position
                        if (position == null) {
                            scrollState.animateScrollToItem(itemForProgress(command.percent, scrollState.layoutInfo.totalItemsCount))
                        } else {
                            scrollToPosition(scrollState, position, firstBlock)
                        }
                    }
                }
                else -> Unit
            }
        }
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
            .collect { (progress, position) -> remote.onScroll(progress, position) }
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
 * Lets the phone control [viewModel]'s tab on this TV ([tabId], whether or not it loads) and tells it what the screen
 * shows; pass the result to the [TabScreen] for the scrolling.
 */
@Composable
internal fun rememberTvRemote(receiver: CastReceiver, tabId: String?, viewModel: TabViewModel, state: TabUiState): TvRemote {
    // kept out of composition: reading it there would redraw the whole tab screen as it scrolls
    val scroll = remember { MutableStateFlow(0f to null as Float?) }
    LaunchedEffect(receiver, viewModel) { receiver.commands.collect(viewModel::onRemoteCommand) }

    // the screen may open after the command to open the tab arrived
    val open by receiver.pendingOpen.collectAsState()
    val loadedTabId = state.tab?.tabId
    LaunchedEffect(open, loadedTabId) {
        val pending = open
        if (pending != null && pending.tabId == loadedTabId) {
            viewModel.onRemoteOpen(pending)
            receiver.openApplied(pending)
        }
    }

    // a tab this TV can't load may come from the phone, each time it asks for it
    val phoneMayHaveTab = loadedTabId == null && state.loadingState.phoneMayHaveTab()
    LaunchedEffect(receiver, tabId, phoneMayHaveTab) {
        if (phoneMayHaveTab && tabId != null) {
            if (receiver.pendingOpen.value?.tabId == tabId) receiver.requestContent(tabId)
            receiver.commands.collect { if (it is CastCommand.OpenTab && it.tabId == tabId) receiver.requestContent(tabId) }
        }
    }

    val screen = remember(receiver) { receiver.screenOpened() }
    LaunchedEffect(screen, viewModel) {
        combine(viewModel.state, scroll) { tabState, (progress, position) ->
            tabState.takeIf { it.tab != null }?.toCastState(progress, position)
        }.collect { if (it != null) screen.publish(it) }
    }
    DisposableEffect(screen) { onDispose { screen.close() } }

    return remember(receiver) { TvRemote(receiver.commands, onScroll = { progress, position -> scroll.value = progress to position }, phoneConnected = receiver.phoneConnected) }
}
