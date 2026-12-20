package com.gbros.tabslite.data.proxy

import com.gbros.tabslite.utilities.AppLog
import com.gbros.tabslite.utilities.TAG
import com.gbros.tabslite.utilities.TabsBackend.NoInternetException
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlin.coroutines.cancellation.CancellationException

/** Collects the songs the user opens and sends them to tabslite.com's anonymous view counts in batches */
internal class TabViewBatch(private val api: TabsLiteApi) {
    /** Song IDs opened and not sent yet, oldest first */
    private val pending = mutableListOf<String>()

    /** Held while [pending] changes or a batch is sent, so each view is sent once */
    private val lock = Mutex()

    /** Adds a view of [songId], sending the batch once it's full; never throws for a failed send */
    suspend fun add(songId: String) {
        if (songId.isBlank()) return
        lock.withLock {
            pending.add(songId)
            if (pending.size >= TabsLiteApi.MAX_VIEWS_PER_REQUEST) sendLocked()
        }
    }

    /** Sends the views not sent yet, as when the app goes to the background; never throws for a failed send */
    suspend fun flush() = lock.withLock { sendLocked() }

    /** Sends [pending] in requests of at most [TabsLiteApi.MAX_VIEWS_PER_REQUEST]; call with [lock] held */
    private suspend fun sendLocked() {
        while (pending.isNotEmpty()) {
            val batch = pending.take(TabsLiteApi.MAX_VIEWS_PER_REQUEST)
            try {
                api.recordViews(batch)
                AppLog.d(TAG, "Sent ${batch.size} song views")
            } catch (ex: CancellationException) {
                throw ex
            } catch (ex: NoInternetException) {
                // kept for the next send, but capped so a long time offline can't grow it without end
                AppLog.i(TAG, "Couldn't send ${batch.size} song views; trying again later: ${ex.message}")
                if (pending.size > MAX_PENDING) pending.subList(0, pending.size - MAX_PENDING).clear()
                return
            } catch (ex: Exception) {
                // the server refused them, so sending them again would fail again
                AppLog.w(TAG, "tabslite.com refused ${batch.size} song views", ex)
            }
            pending.subList(0, batch.size).clear()
        }
    }

    companion object {
        /** The most views kept while they can't be sent */
        private const val MAX_PENDING = 100
    }
}
