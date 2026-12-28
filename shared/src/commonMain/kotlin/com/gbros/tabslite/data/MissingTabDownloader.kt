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
import kotlinx.coroutines.flow.dropWhile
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
 * Downloads the tabs in playlists or with a tag that haven't been downloaded, so adding a tab to one only
 * needs to insert the entry.
 */
internal class MissingTabDownloader(
    /** Where downloaded tabs are stored */
    private val database: AppDatabase,
    /** Where missing tabs are downloaded from */
    private val backend: TabsBackend,
    /** Runs the watching and the downloads */
    private val scope: CoroutineScope,
) {
    /** [database]'s DAO */
    private val dataAccess = database.dataAccess()

    /** Where the downloads stand */
    private data class Downloads(
        /** Tabs being downloaded right now */
        val fetching: Set<String> = emptySet(),
        /** Tabs whose last download failed for lack of internet or unexpectedly; [retry] tries them again */
        val failed: Set<String> = emptySet(),
        /** Tabs the server didn't return with content; only [retryUnavailable] or an app restart tries them again */
        val unavailable: Set<String> = emptySet(),
        /** The [failed] tabs whose download failed for lack of internet, which are retried automatically */
        val failedOffline: Set<String> = emptySet(),
        /** Whether the automatic retries after failures for lack of internet ran out; [retry] resets it */
        val gaveUpRetrying: Boolean = false,
    )

    /** Where the downloads stand */
    private val downloads = MutableStateFlow(Downloads())

    /** Goes up to make the downloader look again at which tabs are missing */
    private val retries = MutableStateFlow(0)
    /** The device's connection, as last reported to [onNetworkStateChanged] */
    private val networkState = MutableStateFlow(NetworkState.Available)

    /** Returns once the app can use the network again after it couldn't; if it can now, that's after the next time it's lost */
    suspend fun awaitReconnected() {
        networkState.dropWhile { it == NetworkState.Available }.first { it == NetworkState.Available }
    }
    /** Whether [start] has been called */
    private val started = AtomicBoolean(false)

    /** How many automatic retries there have been since a download last worked or [retry] was called */
    private val automaticRetries = AtomicInt(0)
    /** Whether an automatic retry is waiting to run */
    private val automaticRetryScheduled = AtomicBoolean(false)

    /** Only the first call does anything */
    @OptIn(FlowPreview::class)
    fun start() {
        if (!started.compareAndSet(false, true)) return

        combine(dataAccess.observeEmptySavedTabIds().distinctUntilChanged(), retries) { emptyIds, _ -> emptyIds }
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

    /** Records how the device's connection changed; when it comes back, failed downloads are tried again */
    fun onNetworkStateChanged(state: NetworkState) {
        val previous = networkState.getAndUpdate { state }
        AppLog.d(TAG, "Network state changed from $previous to $state")
        if (state == NetworkState.Available && previous != NetworkState.Available) {
            retry()
        }
    }

    /** Tries again to download the tabs whose download failed, and restarts the automatic retries */
    fun retry() {
        automaticRetries.store(0)
        retryFailed()
    }

    /** [tabIds] may have been marked unavailable when the user couldn't read them */
    fun retryUnavailable(tabIds: Set<String>) {
        if (tabIds.isEmpty()) return
        downloads.update { it.copy(unavailable = it.unavailable - tabIds) }
        retries.update { it + 1 }
    }

    /**
     * Returns whether some of [tabIds] couldn't be downloaded because the device isn't connected to
     * the internet. [onProgressChange] gets the share downloaded so far, from 0 to 1.
     */
    suspend fun await(tabIds: Set<String>, onProgressChange: (progress: Float) -> Unit): Boolean {
        var tabsToDownload: Int? = null
        return combine(dataAccess.observeEmptySavedTabIds(), downloads, networkState) { emptyIds, state, network ->
            val remaining = emptyIds.filter { it in tabIds && it !in state.unavailable }
            val total = tabsToDownload ?: remaining.size.coerceAtLeast(1).also { tabsToDownload = it }
            onProgressChange((1f - remaining.size.toFloat() / total).coerceIn(0f, 1f))

            when {
                remaining.isEmpty() -> false
                remaining.any { it !in state.failed } -> null
                // the system blocks the app's network access (e.g. the screen is off), or says the
                // device is connected and they're tried again soon
                remaining.any { it in state.failedOffline } && network != NetworkState.None && !state.gaveUpRetrying -> null
                else -> remaining.any { it in state.failedOffline }
            }
        }.filterNotNull().first()
    }

    /** Clears the failed downloads, so the watcher in [start] downloads them again */
    private fun retryFailed() {
        downloads.update { it.copy(failed = emptySet(), failedOffline = emptySet(), gaveUpRetrying = false) }
        retries.update { it + 1 }
    }

    /**
     * Downloads fail for lack of internet while connected right after the network comes back, while
     * Firestore is still reconnecting, and on phones that cut off apps in the background silently.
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
            if (networkState.value == NetworkState.Available && downloads.value.failedOffline.isNotEmpty()) {
                AppLog.i(TAG, "Retrying the playlist tab downloads that failed for lack of internet (attempt ${attempt + 1})")
                retryFailed()
            }
        }
    }

    /** Downloads and stores one batch of tabs, recording how it went in [downloads] */
    private suspend fun download(batch: List<String>) {
        var failed = emptySet<String>()
        var unavailable = emptySet<String>()
        var failedOffline = emptySet<String>()
        var worked = false
        try {
            AppLog.i(TAG, "Fetching batch of ${batch.size} empty tabs.")
            val tabs = backend.fetchTabs(batch)
            // one statement per batch, rather than Room's per-tab upsert
            database.upsertTabs(tabs)
            unavailable = batch.toSet() - tabs.filter { it.content.isNotBlank() }.map { it.tabId }.toSet()
            worked = true
        } catch (ex: CancellationException) {
            throw ex
        } catch (ex: TabsBackend.NoInternetException) {
            AppLog.i(TAG, "Empty tab fetch failed: no internet. Will retry once the internet is back.", ex)
            failed = batch.toSet()
            failedOffline = failed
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
                    failedOffline = state.failedOffline + failedOffline,
                )
            }
            if (failedOffline.isNotEmpty()) scheduleAutomaticRetry()
            if (worked) automaticRetries.store(0)
        }
    }

    private companion object {
        /** How long to wait before each automatic retry, in ms; a failure after the last one sets [Downloads.gaveUpRetrying] */
        val AUTOMATIC_RETRY_DELAYS_MS = listOf(2_000L, 4_000L, 8_000L, 16_000L, 32_000L, 60_000L)
    }
}
