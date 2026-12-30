package com.gbros.tabslite.ui.tab

import com.gbros.tabslite.LoadingState
import com.gbros.tabslite.data.cast.CastTvMessage
import com.gbros.tabslite.ui.common.Message

/** What the TV tells the phone remote about this screen, with [progress] as from [scrollProgress] and [position] from [contentPosition] */
fun TabUiState.toCastState(progress: Float, position: Float? = null): CastTvMessage.State = CastTvMessage.State(
    tabId = tab?.tabId,
    title = tab?.songName,
    transpose = transpose,
    simplify = chords.simplify.active,
    autoscroll = !autoscroll.paused,
    autoscrollSpeed = autoscroll.sliderPosition,
    progress = progress,
    fontSizeSp = fontSizeSp,
    useFlats = chords.useFlats,
    chords = chordNames.takeIf { content.isNotEmpty() },
    simplifyLevel = chords.simplify.level.takeIf { chords.simplify.active },
    position = position,
)

/**
 * Whether a tab that ended up in this state on the TV may be one the phone can send instead: a private
 * tab, say, or one the TV can't download. Not one that was taken down.
 */
fun LoadingState.phoneMayHaveTab(): Boolean = this is LoadingState.Error && message != Message.TabUnavailableForLegalReasons

/** Whether the TV says it shows the tab [tabId]; never for null, a tab that hasn't loaded. It may since have lost its link to this phone. */
internal fun CastTvMessage.State.shows(tabId: String?): Boolean = tabId != null && this.tabId == tabId

/** Whether transposing by [a] and by [b] half steps gives the same key, as 11 and -1 do */
internal fun sameKey(a: Int, b: Int): Boolean = (a - b).mod(12) == 0

/** The half steps a TV says it's transposed by ([onTv], from 0 to 11 on some TVs) as this phone says them ([here], null for another tab) if they're the same key */
internal fun tvTranspose(onTv: Int, here: Int?): Int = if (here != null && sameKey(onTv, here)) here else onTv

/** From 0 at the top to 1 when the last item is visible */
fun scrollProgress(firstVisibleIndex: Int, lastVisibleIndex: Int, totalItems: Int): Float {
    if (totalItems <= 1) return 0f
    val lastStart = (totalItems - 1).toFloat()
    if (lastVisibleIndex >= totalItems - 1) return 1f
    return (firstVisibleIndex / lastStart).coerceIn(0f, 1f)
}

/** The index of the item to scroll to for [progress] (0 to 1) through [totalItems], the reverse of [scrollProgress] */
fun itemForProgress(progress: Float, totalItems: Int): Int =
    if (totalItems <= 1) 0 else (progress.coerceIn(0f, 1f) * (totalItems - 1) + 0.5f).toInt().coerceIn(0, totalItems - 1)

/** An item a list shows: its [index], where its top is from the top of the view ([offsetPx], negative once scrolled past) and its height ([sizePx]) */
data class ShownItem(val index: Int, val offsetPx: Int, val sizePx: Int)

/**
 * Where [atPx] from the top of the view is in the tab's content: the content block's index (counted from item [firstBlockItemIndex]) plus
 * how far through it, or -1 to 0 in the header. Skips item [coveredIndex] (pinned chords stuck at the top); null if no item is there.
 */
fun contentPosition(items: List<ShownItem>, atPx: Int, firstBlockItemIndex: Int, coveredIndex: Int? = null): Float? {
    val item = items.firstOrNull { it.index != coveredIndex && it.offsetPx <= atPx && atPx < it.offsetPx + it.sizePx }
        ?: return null
    val fraction = ((atPx - item.offsetPx).toFloat() / item.sizePx.coerceAtLeast(1)).coerceIn(0f, 1f)
    return if (item.index < firstBlockItemIndex) {
        (item.index + fraction) / firstBlockItemIndex - 1f
    } else {
        item.index - firstBlockItemIndex + fraction
    }
}

/** The list item a content [position] (as from [contentPosition]) is in */
fun itemIndexForPosition(position: Float, firstBlockItemIndex: Int): Int =
    if (position < 0f) {
        ((position + 1f) * firstBlockItemIndex).toInt().coerceIn(0, (firstBlockItemIndex - 1).coerceAtLeast(0))
    } else {
        firstBlockItemIndex + position.toInt()
    }

/**
 * How far to scroll, in px, to bring the content [position] to [atPx] from the top of the view, or null if its item
 * isn't shown, in which case scroll to [itemIndexForPosition] first
 */
fun scrollDeltaToPosition(position: Float, items: List<ShownItem>, atPx: Int, firstBlockItemIndex: Int, coveredIndex: Int? = null): Float? {
    val index = itemIndexForPosition(position, firstBlockItemIndex)
    val item = items.firstOrNull { it.index == index && it.index != coveredIndex } ?: return null
    val fraction = if (position < 0f) (position + 1f) * firstBlockItemIndex - index else position - position.toInt()
    return item.offsetPx + fraction.coerceIn(0f, 1f) * item.sizePx - atPx
}
