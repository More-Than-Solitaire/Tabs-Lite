package com.gbros.tabslite.ui.tab

import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalFontFamilyResolver
import androidx.compose.ui.text.TextMeasurer
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.LayoutDirection
import com.gbros.tabslite.data.SongColumns
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull

/** How long to wait for the text to have its new size before scrolling to the start of the song, in milliseconds */
private const val RESIZE_TIMEOUT_MS = 1_000L

/**
 * Finds the biggest text size at which the whole song of [state] is on the [page] at once, from its first line and in its [columns], passes
 * it to [onFitTextSize] (null if there's none) and scrolls to that line. [top] and [bottom] are how much of the page is covered, in pixels.
 */
@Composable
internal fun rememberFitText(
    state: TabUiState,
    scrollState: LazyListState,
    columns: SongColumns,
    page: () -> IntSize,
    top: () -> Int,
    bottom: Int,
    firstBlockItemIndex: Int,
    onFitTextSize: (fontSizeSp: Float?) -> Unit,
): () -> Unit {
    val scope = rememberCoroutineScope()
    val density = LocalDensity.current
    val fontResolver = LocalFontFamilyResolver.current
    val currentFontSizeSp by rememberUpdatedState(state.fontSizeSp)
    return fit@{
        val size = page()
        val covered = top()
        val content = state.content
        if (content.isEmpty() || size == IntSize.Zero) return@fit
        scope.launch {
            // it lays the song out many times over, which would hold up the screen
            val fontSizeSp = withContext(Dispatchers.Default) {
                val measurer = TabContentMeasurer(
                    measurer = TextMeasurer(fontResolver, density, LayoutDirection.Ltr, cacheSize = 0),
                    density = density,
                    fontStyle = state.fontStyle,
                    notation = state.chords.chordNotation,
                    compactSpacing = state.compactSpacing,
                )
                val longestFixedLine = longestFixedLine(content)
                TabPageLayout.largestTextSize { candidate ->
                    val layout = density.songColumnsLayout(columns, size, covered, bottom, longestFixedLine, candidate, state.compactSpacing)
                    measurer.fits(content, candidate, layout.width, layout.readableHeight)
                }
            }
            onFitTextSize(fontSizeSp)
            if (fontSizeSp == null) return@launch
            withTimeoutOrNull(RESIZE_TIMEOUT_MS) { snapshotFlow { currentFontSizeSp }.first { it == fontSizeSp } }
            withFrameNanos {}
            scrollState.scrollToItem(firstBlockItemIndex, -covered)
        }
    }
}
