package com.gbros.tabslite.ui.tab

import androidx.compose.foundation.gestures.scrollBy
import androidx.compose.foundation.lazy.LazyListLayoutInfo
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.withFrameMillis
import com.gbros.tabslite.data.cast.CastTvMessage
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.emptyFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.isActive
import kotlin.math.abs
import kotlin.math.exp

/** How the phone's tab keeps in step with the TV showing it while casting */
data class CastScrollSync(
    /** What the TV last said it shows */
    val tv: CastTvMessage.State?,
    /** Whether the TV shows this tab and can be told what to do: only then do the two scroll together */
    val together: Boolean,
    /** The user scrolled the phone's tab to the content position ([contentPosition]), [percent] (0..1) of the way through */
    val onScrolledTo: (position: Float, percent: Float) -> Unit,
    /** The remote's page buttons (true for down) while Smart Scroll leads on the phone, which then pages itself */
    val pages: Flow<Boolean> = emptyFlow(),
)

/** How long the phone takes to close most of the gap to where the TV is, in milliseconds: quick, but smooth between the TV's updates */
private const val FOLLOW_TIME_CONSTANT_MS = 80f

/**
 * Scrolls [scrollState] along with the TV, and moves the TV to wherever the user scrolls it, or while [phoneLeads]
 * (Smart Scroll following chords on the phone) only the latter. Content blocks start at the item [firstBlockItemIndex];
 * [coveredIndex] is the pinned chords' item, which covers the top of the tab once stuck.
 */
@Composable
internal fun CastScrollSyncEffects(sync: CastScrollSync, scrollState: LazyListState, firstBlockItemIndex: Int, coveredIndex: Int?, phoneLeads: Boolean = false) {
    val latest by rememberUpdatedState(sync)
    val leads by rememberUpdatedState(phoneLeads)
    val firstBlock by rememberUpdatedState(firstBlockItemIndex)
    val covered by rememberUpdatedState(coveredIndex)
    val follower = remember { CastScrollFollower() }

    /** The px from the top of the list the two screens line up at: under the pinned chords while they're stuck there */
    fun readingLinePx(items: List<ShownItem>): Int {
        val chords = covered?.let { index -> items.firstOrNull { it.index == index } } ?: return 0
        return if (scrollState.firstVisibleItemIndex >= chords.index) (chords.offsetPx + chords.sizePx).coerceAtLeast(0) else 0
    }

    LaunchedEffect(scrollState, follower) {
        var lastTv: CastTvMessage.State? = null
        var userScrolled = false
        var lastFrameMs = 0L
        while (isActive) {
            if (!latest.together) {
                snapshotFlow { latest.together }.first { it }
                lastTv = null
            }
            val nowMs = withFrameMillis { it }
            val elapsedMs = (nowMs - lastFrameMs).coerceIn(0, 100)
            lastFrameMs = nowMs
            val layout = scrollState.layoutInfo
            val items = layout.shownItems()
            val line = readingLinePx(items)
            val position = contentPosition(items, line, firstBlock, covered)

            // the follower's own scrolling is over between frames, so a scroll still going is the user's (or the
            // page turner's), which the TV then follows
            if (scrollState.isScrollInProgress) {
                if (position != null) {
                    follower.onUserScrolled(position, nowMs)
                    latest.onScrolledTo(position, layout.progress())
                }
                userScrolled = true
                continue
            }
            if (userScrolled && position != null) {
                // where it came to rest, in case the last one sent was dropped as too soon after another
                follower.onUserScrolled(position, nowMs)
                latest.onScrolledTo(position, layout.progress())
            }
            userScrolled = false

            val tv = latest.tv
            if (tv !== lastTv) {
                lastTv = tv
                tv?.position?.let { follower.onTvPosition(it, nowMs, tv.autoscroll) }
            }
            // the TV's states only echo where the phone was a moment ago, and following them would pull it back
            val leading = leads
            val target = if (leading) null else follower.target(nowMs)
            if (target != null && position != null) {
                val delta = scrollDeltaToPosition(target, items, line, firstBlock, covered)
                if (delta == null) {
                    scrollState.scrollToItem(itemIndexForPosition(target, firstBlock))
                    continue
                }
                if (abs(delta) >= 1f) {
                    val step = delta * (1f - exp(-elapsedMs / FOLLOW_TIME_CONSTANT_MS))
                    scrollState.scrollBy(if (abs(step) < 1f) delta else step)
                    continue
                }
            }
            // nothing to do until the TV moves or the user scrolls; asking for frames meanwhile would keep the display busy
            if (tv?.autoscroll != true || follower.leading || leading) {
                snapshotFlow { scrollState.isScrollInProgress || latest.tv !== tv || !latest.together || leads != leading }.first { it }
            }
        }
    }
}

/** How far through the tab the list is, 0 to 1, for TVs that don't know content positions */
private fun LazyListLayoutInfo.progress(): Float =
    scrollProgress(visibleItemsInfo.firstOrNull()?.index ?: 0, visibleItemsInfo.lastOrNull()?.index ?: 0, totalItemsCount)
