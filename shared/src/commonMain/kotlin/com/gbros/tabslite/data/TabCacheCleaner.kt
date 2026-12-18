package com.gbros.tabslite.data

import com.gbros.tabslite.utilities.LowStorage
import kotlinx.coroutines.sync.Mutex
import kotlin.time.Clock

/**
 * Runs at most once every [MIN_INTERVAL_MS], since compacting rewrites the whole database file.
 * [now] is in ms since the epoch.
 */
class TabCacheCleaner(
    /** Clears the content of the tabs that aren't in use */
    private val tabs: TabRepository,
    /** Stores when the tabs were last cleared */
    private val dataAccess: DataAccess,
    /** Called after content is cleared, to compact the database file (VACUUM on Android) */
    private val compactDatabase: () -> Unit,
    /** The current time, in ms since the epoch */
    private val now: () -> Long = { Clock.System.now().toEpochMilliseconds() },
) {
    /** Held while clearing, so two clears never overlap */
    private val running = Mutex()

    /** Returns how many tabs' content was cleared, or null if it wasn't due */
    suspend fun clearIfStorageIsLow(usableBytes: Long, totalBytes: Long): Int? {
        if (!LowStorage.isLow(usableBytes, totalBytes)) return null
        if (!running.tryLock()) return null
        try {
            val time = now()
            val lastCleared = dataAccess.getPreferenceValue(Preference.LAST_TAB_CACHE_CLEAR)?.toLongOrNull()
            // a last time in the future means the clock was changed, so it's due
            if (lastCleared != null && time - lastCleared in 0 until MIN_INTERVAL_MS) return null

            // saved first, so a failure below isn't retried every time the app is opened
            dataAccess.upsert(Preference(Preference.LAST_TAB_CACHE_CLEAR, time.toString()))
            val cleared = tabs.clearUnusedContent()
            if (cleared > 0) compactDatabase()
            return cleared
        } finally {
            running.unlock()
        }
    }

    companion object {
        /** The shortest time between two clears, in ms: one day */
        const val MIN_INTERVAL_MS = 24L * 60L * 60L * 1000L
    }
}
