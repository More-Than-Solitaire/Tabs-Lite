package com.gbros.tabslite.data.sync

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.delay

/** The first wait before trying again, in milliseconds */
internal const val MIN_BACKOFF_MS = 5_000L

/** The longest wait before trying again, in milliseconds */
internal const val MAX_BACKOFF_MS = 5 * 60_000L

/**
 * What [block] returns once it succeeds, however often it has to be tried. After each failure it calls [onFailure] and waits, twice as long
 * each time up to [MAX_BACKOFF_MS]. Cancellation isn't a failure, so it ends the retries.
 */
internal suspend fun <T> retryWithBackoff(onFailure: (ex: Exception, waitMs: Long) -> Unit, block: suspend () -> T): T {
    var waitMs = MIN_BACKOFF_MS
    while (true) {
        try {
            return block()
        } catch (ex: CancellationException) {
            throw ex
        } catch (ex: Exception) {
            onFailure(ex, waitMs)
            delay(waitMs)
            waitMs = (waitMs * 2).coerceAtMost(MAX_BACKOFF_MS)
        }
    }
}
