@file:OptIn(ExperimentalAtomicApi::class)

package com.gbros.tabslite.data

import com.gbros.tabslite.data.PlaylistRepository.NetworkState
import com.gbros.tabslite.utilities.AppLog
import com.gbros.tabslite.utilities.ErrorReports
import com.gbros.tabslite.utilities.NotFoundException
import com.gbros.tabslite.utilities.TAG
import com.gbros.tabslite.utilities.TabsBackend
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.FlowPreview
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.debounce
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.getAndUpdate
import kotlinx.coroutines.flow.launchIn
import kotlinx.coroutines.flow.onEach
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlin.concurrent.atomics.AtomicBoolean
import kotlin.concurrent.atomics.AtomicInt
import kotlin.concurrent.atomics.ExperimentalAtomicApi
import kotlin.concurrent.atomics.incrementAndFetch

/**
 * Downloads, in the background, the tabs that are in a playlist but haven't been downloaded, so
 * adding a tab to a playlist only needs to insert the entry. Downloads that fail for lack of
 * internet are tried again when the network comes back or [retry] is called.
 */
internal class MissingTabDownloader(
    private val database: AppDatabase,
    private val backend: TabsBackend,
    private val scope: CoroutineScope,
) {
    private val dataAccess = database.dataAccess()

    /**
     * Where the downloads stand
     *
     * @param fetching Tabs being downloaded right now
     * @param failed Tabs whose last download failed for lack of internet or unexpectedly. They're
     * tried again by [retry].
     * @param unavailable Tabs the server doesn't have or won't return. They aren't tried again
     * until the app restarts.
     * @param waitingForInternet Whether the last download failed for lack of internet
     * @param gaveUpRetrying Whether the automatic retries of downloads that failed for lack of
     * internet while the device was connected ran out. They're tried again on a network change or
     * [retry].
     */
    private data class Downloads(
        val fetching: Set<String> = emptySet(),
        val failed: Set<String> = emptySet(),
        val unavailable: Set<String> = emptySet(),
        val waitingForInternet: Boolean = false,
        val gaveUpRetrying: Boolean = false,
    )

    private val downloads = MutableStateFlow(Downloads())

    /** Goes up to make the downloader look again at which tabs are missing */
    private val retries = MutableStateFlow(0)
    private val networkState = MutableStateFlow(NetworkState.Available)
    private val started = AtomicBoolean(false)

    /**
     * How many automatic retries there have been since downloads last worked or were retried for a reason
     */
    private val automaticRetries = AtomicInt(0)
    private val automaticRetryScheduled = AtomicBoolean(false)

    /**
     * Start watching for missing tabs and downloading them in batches. Only the first call does
     * anything.
     */
    @OptIn(FlowPreview::class)
    fun start() {
        if (!started.compareAndSet(false, true)) return

        combine(dataAccess.observeEmptyPlaylistTabIds().distinctUntilChanged(), retries) { emptyIds, _ -> emptyIds }
            .debounce(500) // batch changes that arrive together
            .onEach { emptyIds ->
                var idsToFetch = emptyList<String>()
                downloads.update { state ->
                    idsToFetch = emptyIds.filter { it !in state.fetching && it !in state.failed && it !in state.unavailable }
                    state.copy(fetching = state.fetching + idsToFetch)
                }
                if (idsToFetch.isEmpty()) return@onEach

                AppLog.d(TAG, "New empty tabs to fetch: ${idsToFetch.size}")
                idsToFetch.chunked(TabsBackend.MAX_TABS_PER_FETCH).forEach { batch -> scope.launch { download(batch) } }
            }
            .launchIn(scope)
    }

    /**
     * Tell the downloader how the device's connection changed, so downloads that failed for lack
     * of internet start again once it's back
     */
    fun onNetworkStateChanged(state: NetworkState) {
        val previous = networkState.getAndUpdate { state }
        AppLog.d(TAG, "Network state changed from $previous to $state")
        if (state == NetworkState.Available && previous != NetworkState.Available) {
            retry()
        }
    }

    /**
     * Try again to download the tabs whose download failed
     */
    fun retry() {
        automaticRetries.store(0)
        retryFailed()
    }

    /**
     * Try again to download [tabIds], which may have been marked unavailable when the user
     * couldn't read them
     */
    fun retryUnavailable(tabIds: Set<String>) {
        if (tabIds.isEmpty()) return
        downloads.update { it.copy(unavailable = it.unavailable - tabIds) }
        retries.update { it + 1 }
    }

    /**
     * Wait until [tabIds] are downloaded, or can't be for now
     *
     * @param onProgressChange Called with the share of [tabIds] downloaded so far, from 0 to 1
     * @return Whether some of them couldn't be downloaded because the device isn't connected to the
     * internet
     */
    suspend fun await(tabIds: Set<String>, onProgressChange: (progress: Float) -> Unit): Boolean {
        var tabsToDownload: Int? = null
        return combine(dataAccess.observeEmptyPlaylistTabIds(), downloads, networkState) { emptyIds, state, network ->
            val remaining = emptyIds.filter { it in tabIds && it !in state.unavailable }
            val total = tabsToDownload ?: remaining.size.coerceAtLeast(1).also { tabsToDownload = it }
            onProgressChange((1f - remaining.size.toFloat() / total).coerceIn(0f, 1f))

            when {
                remaining.isEmpty() -> false
                // still downloading, or not started yet
                remaining.any { it !in state.failed } -> null
                // the system blocks the app's network access (e.g. the screen is off), or says the
                // device is connected and they're tried again soon: they're downloaded again once
                // the network is back
                state.waitingForInternet && network != NetworkState.None && !state.gaveUpRetrying -> null
                // failed unexpectedly, or not connected. They're tried again later.
                else -> state.waitingForInternet
            }
        }.filterNotNull().first()
    }

    private fun retryFailed() {
        downloads.update { it.copy(failed = emptySet(), waitingForInternet = false, gaveUpRetrying = false) }
        retries.update { it + 1 }
    }

    /**
     * After a download fails for lack of internet while the system says the device is connected,
     * try again a few times, waiting longer each time. That happens right after the network comes
     * back, while Firestore is still reconnecting, and on phones that cut off apps in the background
     * without telling them. Otherwise a network change or [retry] tries again.
     */
    private fun scheduleAutomaticRetry() {
        if (networkState.value != NetworkState.Available) return
        val attempt = automaticRetries.load()
        if (attempt >= AUTOMATIC_RETRY_DELAYS_MS.size) {
            // the server still can't be reached: stop waiting for it, so an import finishes and
            // says the rest are downloaded later
            downloads.update { it.copy(gaveUpRetrying = true) }
            return
        }
        if (!automaticRetryScheduled.compareAndSet(false, true)) return

        scope.launch {
            delay(AUTOMATIC_RETRY_DELAYS_MS[attempt])
            automaticRetries.incrementAndFetch()
            automaticRetryScheduled.store(false)
            if (networkState.value == NetworkState.Available && downloads.value.waitingForInternet) {
                AppLog.i(TAG, "Retrying the playlist tab downloads that failed for lack of internet (attempt ${attempt + 1})")
                retryFailed()
            }
        }
    }

    /**
     * Download and store one batch of tabs, recording how it went in [downloads]
     */
    private suspend fun download(batch: List<String>) {
        var failed = emptySet<String>()
        var unavailable = emptySet<String>()
        var waitingForInternet: Boolean? = null
        try {
            AppLog.i(TAG, "Fetching batch of ${batch.size} empty tabs.")
            val tabs = backend.fetchTabs(batch)
            // one statement per batch, rather than Room's per-tab upsert
            database.upsertTabs(tabs)
            unavailable = batch.toSet() - tabs.filter { it.content.isNotBlank() }.map { it.tabId }.toSet()
            waitingForInternet = false
        } catch (ex: CancellationException) {
            throw ex
        } catch (ex: TabsBackend.NoInternetException) {
            AppLog.i(TAG, "Empty tab fetch failed: no internet. Will retry once the internet is back.", ex)
            failed = batch.toSet()
            waitingForInternet = true
        } catch (ex: NotFoundException) { // includes UnavailableForLegalReasonsException
            AppLog.w(TAG, "Empty tabs not found: ${ex.message}")
            unavailable = batch.toSet()
        } catch (ex: Exception) {
            ErrorReports.unexpected(TAG, "Exception during empty tab fetch: ${ex.message}", ex, "playlist.download_tabs")
            failed = batch.toSet()
        } finally {
            downloads.update { state ->
                state.copy(
                    fetching = state.fetching - batch.toSet(),
                    failed = state.failed + failed,
                    unavailable = state.unavailable + unavailable,
                    waitingForInternet = waitingForInternet ?: state.waitingForInternet,
                )
            }
            when (waitingForInternet) {
                true -> scheduleAutomaticRetry()
                false -> automaticRetries.store(0)
                null -> {}
            }
        }
    }

    private companion object {
        /**
         * How long to wait before each automatic retry of downloads that failed for lack of internet
         * while the device was connected (see [scheduleAutomaticRetry])
         */
        val AUTOMATIC_RETRY_DELAYS_MS = listOf(2_000L, 4_000L, 8_000L, 16_000L, 32_000L, 60_000L)
    }
}
