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
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.launch
import kotlin.math.roundToInt

/** How the tab screen on a TV is controlled by a phone */
class TvRemote(
    /** The phone's commands; [TvRemoteEffects] carries out the scrolling ones */
    val commands: Flow<CastCommand>,
    /** Called with how far through the tab the screen is scrolled, 0 to 1 */
    val onScrollProgress: (Float) -> Unit,
    /** Whether a phone is casting to this TV now, so its remote shows what the TV leaves out (rating the tab) */
    val phoneConnected: StateFlow<Boolean> = MutableStateFlow(false),
)

/** Scrolls [scrollState] as the phone asks ([lineHeightPx] per line), and reports how far through the tab it is */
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
 * Lets the phone control [viewModel]'s tab on this TV ([tabId], whether or not it loads) and tells it what the screen
 * shows; pass the result to the [TabScreen] for the scrolling.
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

    // a tab this TV can't load may come from the phone, each time it asks for it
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

    return remember(receiver) { TvRemote(receiver.commands, onScrollProgress = { progress = it }, phoneConnected = receiver.phoneConnected) }
}
