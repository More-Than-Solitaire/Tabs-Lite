package com.gbros.tabslite.ui.tab

import com.gbros.tabslite.LoadingState
import com.gbros.tabslite.data.cast.CastTvMessage
import com.gbros.tabslite.ui.common.Message

/**
 * What the TV tells the phone remote about this screen. [progress] is how far through the tab the
 * screen is scrolled (see [scrollProgress]).
 */
fun TabUiState.toCastState(progress: Float): CastTvMessage.State = CastTvMessage.State(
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
)

/**
 * Whether a tab that ended up in this state on the TV may be one the phone can send instead: a private
 * tab, say, or one the TV can't download. Not one that was taken down.
 */
fun LoadingState.phoneMayHaveTab(): Boolean = this is LoadingState.Error && message != Message.TabUnavailableForLegalReasons

/**
 * How far through a list of [totalItems] the first visible item is, from 0 at the top to 1 when
 * the last item is visible, with [firstVisibleIndex] and [lastVisibleIndex] as the list reports them
 */
fun scrollProgress(firstVisibleIndex: Int, lastVisibleIndex: Int, totalItems: Int): Float {
    if (totalItems <= 1) return 0f
    val lastStart = (totalItems - 1).toFloat()
    if (lastVisibleIndex >= totalItems - 1) return 1f
    return (firstVisibleIndex / lastStart).coerceIn(0f, 1f)
}

/**
 * The item to scroll to for [progress] (0..1) through a list of [totalItems], the other way round
 * from [scrollProgress]
 */
fun itemForProgress(progress: Float, totalItems: Int): Int =
    if (totalItems <= 1) 0 else (progress.coerceIn(0f, 1f) * (totalItems - 1) + 0.5f).toInt().coerceIn(0, totalItems - 1)
