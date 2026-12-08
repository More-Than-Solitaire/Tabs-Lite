package com.gbros.tabslite.utilities

/**
 * When the device counts as low on storage. This matches Android's own threshold for its "storage
 * space running out" warning: 5% of the disk, but at most 500 MB.
 */
object LowStorage {
    private const val THRESHOLD_PERCENT = 5L
    private const val THRESHOLD_MAX_BYTES = 500L * 1024L * 1024L

    /**
     * The free space below which a disk of [totalBytes] is low on storage
     */
    fun thresholdBytes(totalBytes: Long): Long = minOf(totalBytes * THRESHOLD_PERCENT / 100, THRESHOLD_MAX_BYTES)

    /**
     * Whether a disk of [totalBytes] with [usableBytes] free is low on storage
     */
    fun isLow(usableBytes: Long, totalBytes: Long): Boolean = totalBytes > 0 && usableBytes < thresholdBytes(totalBytes)
}
