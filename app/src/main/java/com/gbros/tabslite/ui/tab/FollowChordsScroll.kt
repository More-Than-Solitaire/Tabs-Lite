package com.gbros.tabslite.ui.tab

import kotlinx.coroutines.isActive
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.flow.map
import androidx.compose.animation.core.animate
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
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.emptyFlow
import kotlinx.coroutines.flow.filter
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withTimeoutOrNull
import kotlin.math.abs

/** How far down the visible part of the tab (0 to 1) the chord being played is kept, leaving lines below it to read ahead */
private const val READING_LINE = 0.3f

/** How long a move to the next line takes, in ms */
private const val SCROLL_MS = 600

/** The longest a move to a chord off the screen takes, in ms, however far it is */
private const val MAX_GLIDE_MS = 1500

/** Moves smaller than this many pixels (another chord on the same line) are skipped */
private const val MIN_MOVE_PX = 12f

/** After the user scrolls by hand, how long to wait before following again from where they left it */
private const val MANUAL_SCROLL_SETTLE_MS = 700L

/** How long to wait for the chord being played to be laid out before giving up on this move */
private const val POSITION_TIMEOUT_MS = 500L

/** The pixels of [scrollState] each of these pages (true for down) from a cast remote's buttons scrolls by */
internal fun Flow<Boolean>.toScrolls(scrollState: LazyListState): Flow<Float> = map { forward ->
    val layout = scrollState.layoutInfo
    val page = (layout.viewportEndOffset - layout.viewportStartOffset) * PAGE_FRACTION
    if (forward) page else -page
}

/** How much of the screen a page from a remote's buttons moves, as the TV's paging does */
private const val PAGE_FRACTION = 0.45f

/** Where the chord being played is on screen, reported by its [ChordButton] */
class FollowedChordPosition {
    /** The window y of the top of the list */
    var listTop: Float = 0f

    /** The chord being played and the window y of its button, or null before one is laid out */
    var chord by mutableStateOf<Pair<ChordEvent, Float>?>(null)
}

/**
 * While [following], scrolls so [currentChord] stays on a reading line near the top; when following starts or the
 * user stops scrolling by hand, calls [onFollowPositionSet] with the index in [sequence] of the chord on that line,
 * and calls [onLastVisibleChanged] with the last chord wholly on screen (null if none) whenever it changes. It scrolls
 * by each of [scrolls] (pixels, from a page turner or a cast remote), then follows from there as from a scroll by hand.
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
    onLastVisibleChanged: (eventIndex: Int?) -> Unit = {},
    scrolls: Flow<Float> = emptyFlow(),
) {
    var userScrolling by remember { mutableStateOf(false) }
    // scrolling by one of scrolls
    var stepping by remember { mutableStateOf(false) }
    val currentSequence by rememberUpdatedState(sequence)
    val currentOnFollowPositionSet by rememberUpdatedState(onFollowPositionSet)
    val currentOnLastVisibleChanged by rememberUpdatedState(onLastVisibleChanged)
    val currentFollowedChord by rememberUpdatedState(currentChord)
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
        // a block can be a whole verse, so pick its chord about as far through it as the reading line is
        val inBlock = currentSequence.events.filter { it.blockIndex == blockIndex }
        if (inBlock.isEmpty()) return currentSequence.events.firstOrNull { it.blockIndex >= blockIndex }?.index
        val through = ((line - item.offset) / item.size.coerceAtLeast(1)).coerceIn(0f, 1f)
        return inBlock[(inBlock.size * through).toInt().coerceAtMost(inBlock.size - 1)].index
    }

    fun lastVisibleChord(): Int? {
        val layout = scrollState.layoutInfo
        val last = layout.visibleItemsInfo.filter { it.index != currentStickyHeaderItemIndex }.maxByOrNull { it.index } ?: return null
        val blockIndex = last.index - currentFirstBlockItemIndex
        // a block can be many lines, so of the last one on screen count the share of its chords that's shown
        val inBlock = currentSequence.events.filter { it.blockIndex == blockIndex }
        val shown = ((layout.viewportEndOffset - last.offset).toFloat() / last.size.coerceAtLeast(1)).coerceIn(0f, 1f)
        val shownCount = (inBlock.size * shown).toInt()
        return if (shownCount > 0) inBlock[shownCount - 1].index else currentSequence.events.lastOrNull { it.blockIndex < blockIndex }?.index
    }

    LaunchedEffect(following) {
        if (!following) return@LaunchedEffect
        snapshotFlow { lastVisibleChord() }.distinctUntilChanged().collect { currentOnLastVisibleChanged(it) }
    }

    LaunchedEffect(following) {
        // A drag that hadn't settled when following was paused (or the screen hidden) never gets
        // to clear this, and would otherwise stop following for good once it resumes
        userScrolling = false
        if (!following) return@LaunchedEffect
        chordAtReadingLine()?.let(currentOnFollowPositionSet)
        // the chord on the reading line when the drag started; null if none was
        var readingChordAtStart: Int? = null
        scrollState.interactionSource.interactions.collectLatest { interaction ->
            when (interaction) {
                is DragInteraction.Start -> {
                    // a drag already in progress keeps where the first one started
                    if (!userScrolling) readingChordAtStart = chordAtReadingLine()
                    userScrolling = true
                }
                is DragInteraction.Stop, is DragInteraction.Cancel -> {
                    // let a fling finish, then give the player a moment
                    snapshotFlow { scrollState.isScrollInProgress }.first { !it }
                    delay(MANUAL_SCROLL_SETTLE_MS)
                    // follow from the line they left on the reading line, even with the chord being played still in view,
                    // or the tab scrolls back to where they were (ANDROID-7G); a nudge that didn't change the line changes nothing
                    // simplifying the chords meanwhile can leave fewer of them, so neither index may be there any more
                    val start = readingChordAtStart?.let { currentSequence.events.getOrNull(it)?.line }
                    chordAtReadingLine()?.let { index ->
                        val line = currentSequence.events.getOrNull(index)?.line
                        if (line != null && line != start) currentOnFollowPositionSet(index)
                    }
                    userScrolling = false
                    readingChordAtStart = null
                }
            }
        }
    }

    LaunchedEffect(following, scrolls) {
        stepping = false
        if (!following) return@LaunchedEffect
        // still to scroll, so a press while the last one is moving adds to it rather than cutting it short
        var remaining = 0f
        scrolls.collectLatest { distance ->
            remaining += distance
            stepping = true
            try {
                scrollState.scroll {
                    var scrolled = 0f
                    animate(0f, remaining, animationSpec = tween(durationMillis = SCROLL_MS, easing = FastOutSlowInEasing)) { value, _ ->
                        scrollBy(value - scrolled)
                        remaining -= value - scrolled
                        scrolled = value
                    }
                }
                chordAtReadingLine()?.let(currentOnFollowPositionSet)
            } finally {
                // still active when the user's finger took over the scroll, rather than another press
                if (currentCoroutineContext().isActive) remaining = 0f
                stepping = false
            }
        }
    }

    LaunchedEffect(following, currentChord, userScrolling, stepping) {
        val chord = currentChord ?: return@LaunchedEffect
        if (!following || userScrolling || stepping) return@LaunchedEffect

        val itemIndex = currentFirstBlockItemIndex + chord.blockIndex
        val layout = scrollState.layoutInfo
        val shown = layout.visibleItemsInfo.filter { it.index != currentStickyHeaderItemIndex }
        if (shown.isNotEmpty() && shown.none { it.index == itemIndex }) {
            // Glide to a chord off the screen at a pace the player can follow, a screen per SCROLL_MS or so:
            // animateScrollToItem rushes there and snaps the last part, so the player loses their place (ANDROID-79)
            val averageSize = shown.sumOf { it.size }.toFloat() / shown.size
            val from = if (itemIndex > shown.last().index) shown.last() else shown.first()
            val distance = from.offset + (itemIndex - from.index) * averageSize - readingLinePx(layout)
            val screens = abs(distance) / (layout.viewportEndOffset - layout.viewportStartOffset).coerceAtLeast(1)
            val duration = (SCROLL_MS * screens.coerceAtLeast(1f)).toInt().coerceAtMost(MAX_GLIDE_MS)
            scrollState.animateScrollBy(distance, tween(durationMillis = duration, easing = FastOutSlowInEasing))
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
