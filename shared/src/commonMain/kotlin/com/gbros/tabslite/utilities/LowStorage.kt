package com.gbros.tabslite.utilities

/** Matches Android's own threshold for its "storage space running out" warning. */
object LowStorage {
    /** The share of the disk below which storage is low, unless that's more than [THRESHOLD_MAX_BYTES] */
    private const val THRESHOLD_PERCENT = 5L
    /** The most free space that can count as low (500 MiB) */
    private const val THRESHOLD_MAX_BYTES = 500L * 1024L * 1024L

    /** The free space below which a disk of [totalBytes] is low on storage */
    fun thresholdBytes(totalBytes: Long): Long = minOf(totalBytes * THRESHOLD_PERCENT / 100, THRESHOLD_MAX_BYTES)

    /** Whether a disk of [totalBytes] with [usableBytes] free is low on storage; false if [totalBytes] isn't positive */
    fun isLow(usableBytes: Long, totalBytes: Long): Boolean = totalBytes > 0 && usableBytes < thresholdBytes(totalBytes)
}
