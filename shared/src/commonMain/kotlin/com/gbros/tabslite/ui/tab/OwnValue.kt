package com.gbros.tabslite.ui.tab

import com.gbros.tabslite.utilities.AppLog
import com.gbros.tabslite.utilities.ErrorReports
import com.gbros.tabslite.utilities.TAG
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull

/** How long to wait before each new try to load the user's note or rating while the server can't be reached, about a minute in all */
private val OWN_VALUE_RETRY_DELAYS_MS = listOf(1_000L, 2_000L, 4_000L, 8_000L, 16_000L, 30_000L)
/** How many of those tries are made before saying it couldn't be loaded, as it often loads a moment after the app opens */
private const val QUIET_RETRIES = 2

/** Something of the signed-in user's about the tab (their rating or note), kept loaded for the tab and user shown */
internal class OwnValue<T>(
    /** The ViewModel's scope, which loading runs in */
    private val scope: CoroutineScope,
    /** Where it's loaded */
    private val ioDispatcher: CoroutineDispatcher,
    /** The ID of the tab shown, or null until it's loaded */
    private val currentTabId: Flow<String?>,
    /** The signed-in user's ID, or null */
    private val signedInUid: Flow<String?>,
    /** Returns once the connection is back after it was lost */
    private val awaitReconnected: suspend () -> Unit,
    /** What it is, for the logs */
    private val name: String,
    /** Loads it for a tab ID */
    private val fetch: suspend (tabId: String) -> T?,
    /** Shows a value and its loading state */
    private val show: (value: T?, state: NoteState) -> Unit,
) {
    /** The load in progress, or null */
    private var load: Job? = null

    /** The tab and user it's loaded for, or null if there's no tab or nobody is signed in */
    private var loadedFor: Pair<String, String>? = null

    /** A load in progress would overwrite what the user just set. */
    fun cancelLoad() {
        load?.cancel()
    }

    /** Loads it, and again whenever the tab or the user changes */
    fun keepLoaded() {
        scope.launch {
            combine(currentTabId, signedInUid) { id, uid -> id to uid }
                .distinctUntilChanged()
                .collect { (id, uid) ->
                    loadedFor = if (id != null && uid != null) id to uid else null
                    start()
                }
        }
    }

    /** Loads it again after it failed */
    fun retry() = start()

    /** Loads it for [loadedFor], or shows it as loaded with no value if there's nothing to load */
    private fun start() {
        load?.cancel()
        val (id, _) = loadedFor ?: return show(null, NoteState.Loaded)
        show(null, NoteState.Loading)
        load = scope.launch(ioDispatcher) { fetchAndShow(id) }
    }

    /** Loads it for [tabId] and shows it, or shows that loading failed; while the server can't be reached, tries again by itself */
    private suspend fun fetchAndShow(tabId: String) {
        var attempt = 0
        while (true) {
            try {
                return show(fetch(tabId), NoteState.Loaded)
            } catch (ex: CancellationException) {
                throw ex
            } catch (ex: Exception) {
                if (attempt == 0) AppLog.w(TAG, "Couldn't load the user's $name for tab $tabId", ex)
                val retries = ErrorReports.isExpected(ex)
                if (!retries || attempt >= QUIET_RETRIES) show(null, NoteState.Failed)
                if (!retries) return
            }
            attempt = if (awaitRetry(attempt)) 0 else attempt + 1
        }
    }

    /**
     * Waits until it's worth trying again after failed try number [attempt] (from 0), and returns whether that's because the
     * connection came back. Firestore fails at once for a while after the app or connection wakes up, so time alone can be enough.
     */
    private suspend fun awaitRetry(attempt: Int): Boolean {
        val delayMs = OWN_VALUE_RETRY_DELAYS_MS.getOrNull(attempt)
        if (delayMs != null) return withTimeoutOrNull(delayMs) { awaitReconnected() } != null
        awaitReconnected()
        return true
    }
}
