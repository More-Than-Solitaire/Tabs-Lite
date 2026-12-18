package com.gbros.tabslite.utilities

/** Matches Android's own threshold for its "storage space running out" warning. */
object LowStorage {
    private const val THRESHOLD_PERCENT = 5L
    private const val THRESHOLD_MAX_BYTES = 500L * 1024L * 1024L

    fun thresholdBytes(totalBytes: Long): Long = minOf(totalBytes * THRESHOLD_PERCENT / 100, THRESHOLD_MAX_BYTES)

    fun isLow(usableBytes: Long, totalBytes: Long): Boolean = totalBytes > 0 && usableBytes < thresholdBytes(totalBytes)
}
