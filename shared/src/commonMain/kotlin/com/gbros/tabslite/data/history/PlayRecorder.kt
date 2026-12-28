package com.gbros.tabslite.data.history

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.transformLatest
import kotlinx.coroutines.launch
import kotlin.time.Clock
import kotlin.time.Duration
import kotlin.time.Duration.Companion.seconds
import kotlin.time.Instant

/** Puts the tab on one tab screen in the play history: as opened once it loads, and as played once it's being played */
class PlayRecorder internal constructor(
    history: PlayHistoryRepository,
    screenScope: CoroutineScope,
    /** The time */
    private val clock: Clock,
    /** Waits until [clock] reaches the time given */
    private val waitUntil: suspend (Instant) -> Unit,
) {
    /** The tab, once it has loaded */
    private val loadedTabId = MutableStateFlow<String?>(null)

    /** Whether the user can see the tab */
    private val shown = MutableStateFlow(false)

    /** Whether the user started something that says they're playing it */
    private val playing = MutableStateFlow(false)

    init {
        screenScope.launch {
            val playId = history.recordOpened(loadedTabId.filterNotNull().first()) ?: return@launch
            awaitPlayed()
            history.recordPlayed(playId)
        }
    }

    /** The tab [tabId] loaded; only the first call does anything */
    fun onLoaded(tabId: String) {
        loadedTabId.compareAndSet(null, tabId)
    }

    /** The tab came on screen ([visible]) or left it */
    fun onShown(visible: Boolean) {
        shown.value = visible
    }

    /** Autoscroll or chord following started, so the tab counts as played however long it has been open */
    fun onPlaying() {
        playing.value = true
    }

    /** Returns once the tab was on screen for [PLAYED_AFTER] in all, or [onPlaying] was called */
    @OptIn(ExperimentalCoroutinesApi::class)
    private suspend fun awaitPlayed() {
        var remaining = PLAYED_AFTER
        combine(shown, playing) { shown, playing -> shown to playing }.transformLatest { (shown, playing) ->
            if (playing) {
                emit(Unit)
            } else if (shown) {
                val from = clock.now()
                try {
                    waitUntil(from + remaining)
                } finally {
                    // the clock may have been changed meanwhile
                    remaining -= (clock.now() - from).coerceIn(Duration.ZERO, remaining)
                }
                emit(Unit)
            }
        }.first()
    }

    companion object {
        /** How long a tab is on screen before it counts as played rather than only looked at */
        val PLAYED_AFTER: Duration = 60.seconds
    }
}
