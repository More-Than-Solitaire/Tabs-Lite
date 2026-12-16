package com.gbros.tabslite.ui.tab

import androidx.compose.foundation.gestures.animateScrollBy
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.snapshotFlow
import com.gbros.tabslite.data.cast.CastCommand
import com.gbros.tabslite.data.cast.CastReceiver
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.launch
import kotlin.math.roundToInt

/**
 * How the tab screen on a TV is controlled by a phone: the scrolling commands to carry out (the rest
 * go to the [TabViewModel]), and where to report how far the tab is scrolled
 */
class TvRemote(
    val commands: Flow<CastCommand>,
    val onScrollProgress: (Float) -> Unit,
)

/**
 * Scroll [scrollState] as the phone asks, and report how far through the tab it is
 *
 * @param lineHeightPx The height of a line of the tab, for the commands that scroll by lines
 */
@Composable
internal fun TvRemoteEffects(remote: TvRemote, scrollState: LazyListState, lineHeightPx: Float) {
    val lineHeight by rememberUpdatedState(lineHeightPx)
    LaunchedEffect(remote, scrollState) {
        remote.commands.collect { command ->
            when (command) {
                is CastCommand.ScrollBy -> launch {
                    val viewportHeight = scrollState.layoutInfo.viewportSize.height
                    scrollState.animateScrollBy(command.pages * viewportHeight + command.lines * lineHeight)
                }
                is CastCommand.SeekTo -> launch {
                    scrollState.animateScrollToItem(itemForProgress(command.percent, scrollState.layoutInfo.totalItemsCount))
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
            // a hundredth of the tab is plenty for a progress bar
            (progress * 100).roundToInt() / 100f
        }
            .distinctUntilChanged()
            .collect(remote.onScrollProgress)
    }
}

/**
 * Let the phone control [viewModel]'s tab on this TV: pass it the commands, apply the settings of the
 * tab it opened, and tell it what the screen shows. Pass the result to the [TabScreen] for the
 * scrolling.
 *
 * @param tabId The tab the screen was opened for, whether or not it loads
 */
@Composable
internal fun rememberTvRemote(receiver: CastReceiver, tabId: String?, viewModel: TabViewModel, state: TabUiState): TvRemote {
    var progress by remember { mutableFloatStateOf(0f) }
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

    // a tab this TV can't load (a private one, say) may come from the phone, each time it asks for it
    val phoneMayHaveTab = loadedTabId == null && state.loadingState.phoneMayHaveTab()
    LaunchedEffect(receiver, tabId, phoneMayHaveTab) {
        if (phoneMayHaveTab && tabId != null) {
            if (receiver.pendingOpen.value?.tabId == tabId) receiver.requestContent(tabId)
            receiver.commands.collect { if (it is CastCommand.OpenTab && it.tabId == tabId) receiver.requestContent(tabId) }
        }
    }

    val castState = state.toCastState(progress)
    val screen = remember(receiver) { receiver.screenOpened() }
    LaunchedEffect(screen, castState) { if (loadedTabId != null) screen.publish(castState) }
    DisposableEffect(screen) { onDispose { screen.close() } }

    return remember(receiver) { TvRemote(receiver.commands, onScrollProgress = { progress = it }) }
}
