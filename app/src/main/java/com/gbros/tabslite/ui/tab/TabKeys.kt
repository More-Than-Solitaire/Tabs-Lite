package com.gbros.tabslite.ui.tab

import androidx.compose.foundation.gestures.animateScrollBy
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.input.key.key
import com.gbros.tabslite.LoadingState
import com.gbros.tabslite.data.PageTurnerMode
import com.gbros.tabslite.utilities.KeyboardFocus
import com.gbros.tabslite.utilities.LocalIsTv
import com.gbros.tabslite.utilities.OnKeyboardShortcut
import com.gbros.tabslite.utilities.ProvideKeyboardShortcutHelp
import com.gbros.tabslite.utilities.handleShortcut
import com.gbros.tabslite.utilities.modifiers
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.launch

/** On a TV, where the remote's focus can go: the tab, which the remote then scrolls, or the buttons around it */
@Stable
internal class TabFocus {
    /** Whether one of the buttons has the focus, rather than the tab */
    var onControl by mutableStateOf(false)

    /** Focuses the tab */
    val reading = FocusRequester()

    /** Focuses the Back button */
    val back = FocusRequester()

    /** Focuses the top bar's other buttons */
    val topActions = FocusRequester()

    /** Focuses the controls below the tab: the rating and the playlist's */
    val endControls = FocusRequester()
}

/** Handles the keys of a page turner, a TV's remote and a keyboard, and the volume keys, while the tab is on screen */
@Composable
internal fun TabKeys(
    state: TabUiState,
    focus: TabFocus,
    scrollState: LazyListState,
    lineHeightPx: Float,
    /** Takes the distances to scroll while following chords, which then carries on from there rather than scrolling back */
    followScrolls: MutableSharedFlow<Float>,
    /** Whether there's a rating below the tab to move the focus to */
    showRating: Boolean,
    navigation: TabNavigation,
    actions: TabActions,
    chordActions: TabChordActions,
    onToggleAutoscroll: () -> Unit,
    /** A volume key changed the autoscroll speed a step */
    onVolumeKeyStep: (faster: Boolean) -> Unit,
    /** The volume key that changed the autoscroll speed was let go */
    onVolumeKeyReleased: () -> Unit,
    /** A keyboard shortcut changed the autoscroll speed a step */
    onAutoscrollSpeedStep: (faster: Boolean) -> Unit,
) {
    val isTv = LocalIsTv.current
    val coroutineScope = rememberCoroutineScope()
    val scrollBy: (Float) -> Unit = { px ->
        if (state.wantsMicrophone) followScrolls.tryEmit(px) else coroutineScope.launch { scrollState.animateScrollBy(px) }
    }
    OnKeyboardShortcut { event ->
        // moving around with a keyboard, which needs to scroll the tab too, isn't the page turning that's Pro
        val pageKeysOnly = state.pageTurnerNeedsPro || state.pageTurnerMode == PageTurnerMode.Off || KeyboardFocus.onControl
        if (!isTv && KeyboardFocus.tabbing && pageKeysOnly) {
            return@OnKeyboardShortcut handlePageKeyEvent(event, scrollState.layoutInfo.viewportSize.height, scrollBy)
        }
        // a TV's remote sends the same keys, and scrolls without Pro. The key isn't consumed, so a keyboard still moves the focus
        if (!isTv && state.pageTurnerNeedsPro && isPageTurnerPress(event)) {
            actions.onPageTurnerNeedsPro()
            return@OnKeyboardShortcut false
        }
        // handled at the root layout level rather than through Compose focus, so presses work
        // without the user tapping first and never activate whichever button has focus
        handlePageTurnerKeyEvent(
            event = event,
            mode = state.pageTurnerMode,
            onControl = isTv && focus.onControl,
            viewportHeightPx = scrollState.layoutInfo.viewportSize.height,
            lineHeightPx = lineHeightPx,
            onToggleAutoscroll = onToggleAutoscroll,
            scrollBy = scrollBy,
        ).also { handled -> if (handled && !isTv && isPageTurnerPress(event)) actions.onPageTurnerUsed() }
    }

    val volumeKeys = remember { VolumeKeySpeed() }
    // a TV's volume keys are for its sound; Google TV doesn't even send them to apps
    if (!isTv) {
        OnKeyboardShortcut { event ->
            volumeKeys.handle(event, active = state.volumeKeysActive, onStep = onVolumeKeyStep, onRelease = onVolumeKeyReleased)
        }
    }

    if (isTv) {
        OnKeyboardShortcut { event ->
            handleTvRemoteKeyEvent(
                event = event,
                onControl = focus.onControl,
                atTop = !scrollState.canScrollBackward,
                atEnd = !scrollState.canScrollForward,
                viewportHeightPx = scrollState.layoutInfo.viewportSize.height,
                lineHeightPx = lineHeightPx,
                onToggleAutoscroll = onToggleAutoscroll,
                scrollBy = { px -> coroutineScope.launch { scrollState.animateScrollBy(px) } },
                goToTopControls = { focus.back.requestFocus() },
                // the controls at the end that take focus are the rating and the playlist's
                goToEndControls = {
                    if ((state.playlist != null || showRating) && state.loadingState is LoadingState.Success) focus.endControls.requestFocus()
                },
                goToBack = { focus.back.requestFocus() },
                goToTopActions = { focus.topActions.requestFocus() },
            )
        }
    }

    // moving through the playlist from the keyboard is Tabs Lite Pro, as the page turner is; the
    // buttons on screen are for everyone
    val playlist = state.playlist.takeIf { state.chords.isPlus }
    val playlistShortcuts = playlist != null
    ProvideKeyboardShortcutHelp(remember(playlistShortcuts) { tabShortcutHelp(playlistShortcuts) })
    OnKeyboardShortcut { event ->
        handleShortcut(event, tabShortcut(event.key, event.modifiers)) { shortcut ->
            if (shortcut == TabShortcut.NextInPlaylist && playlist?.nextEntryId != null || shortcut == TabShortcut.PreviousInPlaylist && playlist?.previousEntryId != null) actions.onPageTurnerUsed()
            when (shortcut) {
                TabShortcut.TextBigger -> { actions.onZoom(KEYBOARD_ZOOM_FACTOR); actions.onZoomFinished() }
                TabShortcut.TextSmaller -> { actions.onZoom(1 / KEYBOARD_ZOOM_FACTOR); actions.onZoomFinished() }
                TabShortcut.TextReset -> actions.onZoomReset()
                TabShortcut.AutoscrollFaster -> onAutoscrollSpeedStep(true)
                TabShortcut.AutoscrollSlower -> onAutoscrollSpeedStep(false)
                TabShortcut.ToggleFavorite -> if (event.nativeKeyEvent.repeatCount == 0) actions.onFavoriteButtonClick()
                TabShortcut.TransposeUp -> if (state.showsChords) chordActions.onTransposeUpClick() else return@handleShortcut false
                TabShortcut.TransposeDown -> if (state.showsChords) chordActions.onTransposeDownClick() else return@handleShortcut false
                // a held key repeats; toggling on every repeat would flicker autoscroll on and off
                TabShortcut.ToggleAutoscroll -> if (event.nativeKeyEvent.repeatCount == 0) onToggleAutoscroll()
                TabShortcut.NextInPlaylist -> if (playlist?.nextEntryId != null) navigation.toNextSong(playlist) else return@handleShortcut false
                TabShortcut.PreviousInPlaylist -> if (playlist?.previousEntryId != null) navigation.toPreviousSong(playlist) else return@handleShortcut false
            }
            true
        }
    }
}
