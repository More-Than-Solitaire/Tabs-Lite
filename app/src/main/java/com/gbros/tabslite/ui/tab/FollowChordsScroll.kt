package com.gbros.tabslite.ui.tab

import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.gestures.animateScrollBy
import androidx.compose.foundation.interaction.DragInteraction
import androidx.compose.foundation.lazy.LazyListLayoutInfo
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import com.gbros.tabslite.data.chord.ChordEvent
import com.gbros.tabslite.data.chord.ChordSequence
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.filter
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withTimeoutOrNull
import kotlin.math.abs

/**
 * How far down the visible part of the tab the chord being played is kept, leaving the lines
 * after it in view to read ahead
 */
private const val READING_LINE = 0.3f

/** How long a move to the next line takes */
private const val SCROLL_MS = 600

/** Moves smaller than this many pixels (another chord on the same line) are skipped */
private const val MIN_MOVE_PX = 12f

/** After the user scrolls by hand, how long to wait before following again from where they left it */
private const val MANUAL_SCROLL_SETTLE_MS = 1500L

/** How long to wait for the chord being played to be laid out before giving up on this move */
private const val POSITION_TIMEOUT_MS = 500L

/**
 * Where the chord being played is on screen, reported by its [ChordButton]
 */
class FollowedChordPosition {
    /**
     * The window y of the top of the list
     */
    var listTop: Float = 0f

    /**
     * The chord being played and the window y of its button
     */
    var chord by mutableStateOf<Pair<ChordEvent, Float>?>(null)
}

/**
 * While following chords, keeps the chord being played on a reading line about a third of the
 * way down the screen, moving smoothly as the player moves on to the next line. When the user
 * scrolls by hand, following picks up again from the chord on the reading line once they stop.
 *
 * @param following Whether chord following is on and playing
 * @param currentChord The chord being played
 * @param firstBlockItemIndex The index in the list of the first tab content block
 * @param stickyHeaderItemIndex The index in the list of the pinned chords header, if it's shown
 * @param onFollowPositionSet Called with the index in [sequence] of the chord on the reading line
 * when following starts or the user stops scrolling by hand
 */
@Composable
fun FollowChordsScroll(
    scrollState: LazyListState,
    following: Boolean,
    currentChord: ChordEvent?,
    sequence: ChordSequence,
    firstBlockItemIndex: Int,
    stickyHeaderItemIndex: Int?,
    position: FollowedChordPosition,
    onFollowPositionSet: (eventIndex: Int) -> Unit,
) {
    var userScrolling by remember { mutableStateOf(false) }
    val currentSequence by rememberUpdatedState(sequence)
    val currentOnFollowPositionSet by rememberUpdatedState(onFollowPositionSet)
    // the effects below outlive a composition, and pinning or unpinning chords shifts these indexes
    val currentFirstBlockItemIndex by rememberUpdatedState(firstBlockItemIndex)
    val currentStickyHeaderItemIndex by rememberUpdatedState(stickyHeaderItemIndex)

    fun readingLinePx(layout: LazyListLayoutInfo): Float {
        val viewport = layout.viewportEndOffset - layout.viewportStartOffset
        // don't put the chord behind the pinned chords
        val covered = currentStickyHeaderItemIndex?.let { index ->
            layout.visibleItemsInfo.firstOrNull { it.index == index }?.let { (it.offset + it.size).coerceAtLeast(0) }
        } ?: 0
        return covered + (viewport - covered) * READING_LINE
    }

    fun chordAtReadingLine(): Int? {
        val layout = scrollState.layoutInfo
        val line = readingLinePx(layout)
        val item = layout.visibleItemsInfo
            .filter { it.index != currentStickyHeaderItemIndex }
            .firstOrNull { it.offset + it.size > line } ?: return null
        val blockIndex = item.index - currentFirstBlockItemIndex
        return currentSequence.events.firstOrNull { it.blockIndex >= blockIndex }?.index
    }

    // pick up from wherever the tab is when following starts, and after the user scrolls by hand
    LaunchedEffect(following) {
        // A drag that hadn't settled when following was paused (or the screen hidden) never gets
        // to clear this, and would otherwise stop following for good once it resumes
        userScrolling = false
        if (!following) return@LaunchedEffect
        chordAtReadingLine()?.let(currentOnFollowPositionSet)
        scrollState.interactionSource.interactions.collectLatest { interaction ->
            when (interaction) {
                is DragInteraction.Start -> userScrolling = true
                is DragInteraction.Stop, is DragInteraction.Cancel -> {
                    // let a fling finish, then give the player a moment
                    snapshotFlow { scrollState.isScrollInProgress }.first { !it }
                    delay(MANUAL_SCROLL_SETTLE_MS)
                    chordAtReadingLine()?.let(currentOnFollowPositionSet)
                    userScrolling = false
                }
            }
        }
    }

    // move the chord being played to the reading line
    LaunchedEffect(following, currentChord, userScrolling) {
        val chord = currentChord ?: return@LaunchedEffect
        if (!following || userScrolling) return@LaunchedEffect

        val itemIndex = currentFirstBlockItemIndex + chord.blockIndex
        val layout = scrollState.layoutInfo
        if (layout.visibleItemsInfo.none { it.index == itemIndex }) {
            // too far away to be laid out yet: jump close first
            scrollState.animateScrollToItem(itemIndex, -readingLinePx(layout).toInt())
        }

        val chordY = withTimeoutOrNull(POSITION_TIMEOUT_MS) {
            snapshotFlow { position.chord }.filter { it?.first == chord }.first()
        }?.second ?: return@LaunchedEffect
        val move = chordY - position.listTop - readingLinePx(scrollState.layoutInfo)
        if (abs(move) > MIN_MOVE_PX) {
            scrollState.animateScrollBy(move, tween(durationMillis = SCROLL_MS, easing = FastOutSlowInEasing))
        }
    }
}
