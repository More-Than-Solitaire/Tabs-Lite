package com.gbros.tabslite.ui.tab

import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.saveable.Saver
import androidx.compose.runtime.saveable.listSaver
import androidx.compose.runtime.saveable.rememberSaveable
import com.gbros.tabslite.ui.common.TabPlace

/**
 * Where the user is in a tab, which outlives the list's own position: that one is cut back to the top while the tab
 * loads, as it does when a tab goes on as a playlist's entry or when Android closed the app in the meantime.
 */
class TabPlaceKeeper(private val scrollState: LazyListState, private val initial: TabPlace) {
    /** Whether the list is at [initial], so where it's scrolled to is what counts */
    internal var restored = false

    /** Whether the pinned chords are an item of the list, after the header */
    internal var chordsInList = false

    /** Where the tab is scrolled to, or while it's loading, where it will be once it has */
    val place: TabPlace
        get() {
            if (!restored) return initial
            val index = scrollState.firstVisibleItemIndex
            return TabPlace(if (index > 0 && !chordsInList) index + 1 else index, scrollState.firstVisibleItemScrollOffset)
        }

    /** Scrolls to the place it started with, unless that's the top; returns whether autoscroll was running there */
    internal suspend fun restore(): Boolean {
        if (restored) return false
        if (initial.item > 0 || initial.offsetPx > 0) {
            // without pinned chords their place is the start of the music
            val pinned = initial.item == PINNED_CHORDS_ITEM
            val index = if (initial.item > 0 && !chordsInList) (initial.item - 1).coerceAtLeast(1) else initial.item
            scrollState.scrollToItem(index, if (pinned && !chordsInList) 0 else initial.offsetPx)
        }
        restored = true
        return initial.autoscrolling
    }

    companion object {
        /** [TabPlace.item] of the pinned chords */
        private const val PINNED_CHORDS_ITEM = 1

        /** Saves the place; an autoscroll that was already carried on isn't started again */
        internal fun saver(scrollState: LazyListState): Saver<TabPlaceKeeper, Any> = listSaver(
            save = { keeper -> keeper.place.let { listOf(it.item, it.offsetPx, if (it.autoscrolling) 1 else 0) } },
            restore = { (item, offsetPx, autoscrolling) -> TabPlaceKeeper(scrollState, TabPlace(item, offsetPx, autoscrolling == 1)) },
        )
    }
}

/** Keeps the place in the tab [scrollState] scrolls, starting at [initial] */
@Composable
fun rememberTabPlaceKeeper(scrollState: LazyListState, initial: TabPlace = TabPlace()): TabPlaceKeeper =
    rememberSaveable(saver = TabPlaceKeeper.saver(scrollState)) { TabPlaceKeeper(scrollState, initial) }

/** Puts the tab back at [keeper]'s place once its content is shown ([contentShown]), then calls [onContinueAutoscroll] if autoscroll was running */
@Composable
internal fun RestoreTabPlace(keeper: TabPlaceKeeper, contentShown: Boolean, chordsInList: Boolean, onContinueAutoscroll: () -> Unit) {
    val continueAutoscroll by rememberUpdatedState(onContinueAutoscroll)
    SideEffect { keeper.chordsInList = chordsInList }
    LaunchedEffect(keeper, contentShown) {
        if (!contentShown) return@LaunchedEffect
        // this can run before the side effect above
        keeper.chordsInList = chordsInList
        if (keeper.restore()) continueAutoscroll()
    }
}
