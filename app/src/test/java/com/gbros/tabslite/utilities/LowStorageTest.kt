package com.gbros.tabslite.utilities

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** When [LowStorage] considers the device low on storage */
class LowStorageTest {
    /** A megabyte, in bytes */
    private val mb = 1024L * 1024L

    /** A gigabyte, in bytes */
    private val gb = 1024L * mb

    @Test
    fun aSmallDiskIsLowBelowFivePercentFree() {
        assertEquals(400 * mb, LowStorage.thresholdBytes(8_000 * mb))
        assertTrue(LowStorage.isLow(usableBytes = 399 * mb, totalBytes = 8_000 * mb))
        assertFalse(LowStorage.isLow(usableBytes = 400 * mb, totalBytes = 8_000 * mb))
    }

    @Test
    fun aLargeDiskIsLowBelow500Mb() {
        assertEquals(500 * mb, LowStorage.thresholdBytes(256 * gb))
        assertTrue(LowStorage.isLow(usableBytes = 499 * mb, totalBytes = 256 * gb))
        assertFalse(LowStorage.isLow(usableBytes = 1 * gb, totalBytes = 256 * gb))
    }

    @Test
    fun anUnknownDiskSizeIsNotLow() {
        assertFalse(LowStorage.isLow(usableBytes = 0, totalBytes = 0))
    }
}
