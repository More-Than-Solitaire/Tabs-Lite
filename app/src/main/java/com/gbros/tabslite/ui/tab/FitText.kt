package com.gbros.tabslite.ui.tab

import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalFontFamilyResolver
import androidx.compose.ui.text.TextMeasurer
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.LayoutDirection
import com.gbros.tabslite.data.SongColumns
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import kotlin.math.abs

/** How long to wait for the text to have its new size before scrolling to the start of the song, in milliseconds */
private const val RESIZE_TIMEOUT_MS = 1_000L

/** How long the page has to keep its size before the song is fitted to it again, in milliseconds, as dragging the pinned chords changes it all along */
private const val PAGE_SETTLE_MS = 150L

/** How much less of the page can be covered without fitting the song again, in pixels: the pinned chords' height is rounded as they scroll */
private const val COVERED_TOLERANCE_PX = 2

/** The room a song has: a page of [size], in pixels, of which the topmost [covered] are under the status bar and the pinned chords */
private data class SongPage(val size: IntSize, val covered: Int)

/**
 * While [TabUiState.fitSongOnPage] is on, finds the biggest text size at which the whole song of [state] is on the [page] at once, from its
 * first line and in its [columns], and passes it to [onFitTextSize] (null if there's none), again whenever the song or the page changes.
 * [top] and [bottom] are how much of the page is covered, in pixels. It scrolls to the song's first line when it's turned on, and when the
 * size changes after the user scrolled to the song. Returns whether the song is still waiting for its size, so shouldn't be seen yet.
 */
@Composable
internal fun fitSongOnPage(
    state: TabUiState,
    scrollState: LazyListState,
    columns: SongColumns,
    page: () -> IntSize,
    top: () -> Int,
    bottom: Int,
    firstBlockItemIndex: Int,
    onFitTextSize: (fontSizeSp: Float?) -> Unit,
): Boolean {
    val density = LocalDensity.current
    val fontResolver = LocalFontFamilyResolver.current
    val currentFontSizeSp by rememberUpdatedState(state.fontSizeSp)
    val currentPage by rememberUpdatedState(page)
    val currentTop by rememberUpdatedState(top)
    val currentOnFitTextSize by rememberUpdatedState(onFitTextSize)
    val fit = state.fitSongOnPage
    val content = state.content
    var sized by remember(state.tab?.tabId) { mutableStateOf(false) }
    // whether the song was on the screen with fitting off, so turning it on is the user's doing rather than how the tab opened
    val seenUnfitted = remember { mutableStateOf(false) }

    LaunchedEffect(fit, content, columns, bottom, firstBlockItemIndex, density, fontResolver, state.fontStyle, state.chords.chordNotation, state.compactSpacing) {
        if (content.isEmpty()) return@LaunchedEffect
        if (!fit) {
            seenUnfitted.value = true
            sized = true
            return@LaunchedEffect
        }
        val measurer = TabContentMeasurer(
            measurer = TextMeasurer(fontResolver, density, LayoutDirection.Ltr, cacheSize = 0),
            density = density,
            fontStyle = state.fontStyle,
            notation = state.chords.chordNotation,
            compactSpacing = state.compactSpacing,
        )
        val longestFixedLine = longestFixedLine(content)
        var fittedBefore = false
        // before the list is laid out there's no telling how tall the pinned chords are
        snapshotFlow { if (scrollState.layoutInfo.visibleItemsInfo.isEmpty()) null else SongPage(currentPage(), currentTop()).takeIf { it.size != IntSize.Zero } }
            .filterNotNull()
            .distinctUntilChanged { old, new -> old.size == new.size && abs(old.covered - new.covered) <= COVERED_TOLERANCE_PX }
            .collectLatest { (size, covered) ->
                if (fittedBefore) delay(PAGE_SETTLE_MS)
                // it lays the song out many times over, which would hold up the screen
                val fontSizeSp = withContext(Dispatchers.Default) {
                    TabPageLayout.largestTextSize { candidate ->
                        val layout = density.songColumnsLayout(columns, size, covered, bottom, longestFixedLine, candidate, state.compactSpacing)
                        measurer.fits(content, candidate, layout.width, layout.readableHeight)
                    }
                }
                val resized = fontSizeSp != null && fontSizeSp != currentFontSizeSp
                currentOnFitTextSize(fontSizeSp)
                if (fontSizeSp != null) withTimeoutOrNull(RESIZE_TIMEOUT_MS) { snapshotFlow { currentFontSizeSp }.first { it == fontSizeSp } }
                sized = true
                fittedBefore = true
                val turnedOn = seenUnfitted.value
                seenUnfitted.value = false
                if (fontSizeSp != null && (turnedOn || (resized && scrollState.firstVisibleItemIndex >= firstBlockItemIndex))) {
                    withFrameNanos {}
                    scrollState.scrollToItem(firstBlockItemIndex, -covered)
                }
            }
    }
    return fit && !sized && content.isNotEmpty()
}
