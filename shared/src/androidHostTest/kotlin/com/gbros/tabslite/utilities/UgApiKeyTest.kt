package com.gbros.tabslite.utilities

import org.junit.Assert.assertEquals
import org.junit.Test
import java.math.BigInteger
import java.security.MessageDigest
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.TimeZone
import kotlin.random.Random
import kotlin.time.Instant

/** The ultimate-guitar.com API key must stay byte-for-byte what it was before it moved off SimpleDateFormat and MessageDigest */
class UgApiKeyTest {
    /** [epochSeconds] formatted with `SimpleDateFormat` as the old implementation did: the UTC date and unpadded hour */
    private fun oldFormattedTime(epochSeconds: Long): String {
        val format = SimpleDateFormat("yyyy-MM-dd:H", Locale.US)
        format.timeZone = TimeZone.getTimeZone("UTC")
        return format.format(Date(epochSeconds * 1000L))
    }

    /** The API key as the old implementation computed it with `MessageDigest`: the MD5 of the device ID, time and `createLog()` as 32 hex digits */
    private fun oldApiKey(deviceId: String, formattedTime: String): String {
        var ret = BigInteger(1, MessageDigest.getInstance("MD5").digest("$deviceId${formattedTime}createLog()".toByteArray())).toString(16)
        while (ret.length < 32) ret = "0$ret"
        return ret
    }

    /** The API key [UgApiKey] computes for [deviceId] at [epochSeconds] */
    private fun newKey(deviceId: String, epochSeconds: Long) =
        UgApiKey.apiKey(deviceId, UgApiKey.formatServerTime(Instant.fromEpochSeconds(epochSeconds)))

    @Test
    fun theServerTimeIsFormattedAsTheUtcHourWithoutPadding() {
        // 2026-12-09 07:05:09 UTC
        assertEquals("2026-12-09:7", UgApiKey.formatServerTime(Instant.fromEpochSeconds(1_796_799_909)))
        // 2026-01-02 23:59:59 UTC
        assertEquals("2026-01-02:23", UgApiKey.formatServerTime(Instant.fromEpochSeconds(1_767_398_399)))
        assertEquals("1970-01-01:0", UgApiKey.formatServerTime(Instant.fromEpochSeconds(0)))
    }

    @Test
    fun theApiKeyIsPinned() {
        assertEquals(oldApiKey("abc123def4567890", "2026-12-09:7"), newKey("abc123def4567890", 1_796_799_909))
        assertEquals(PINNED_KEY, newKey("abc123def4567890", 1_796_799_909))
    }

    @Test
    fun theApiKeyMatchesTheOldImplementation() {
        val random = Random(42)
        repeat(2_000) {
            val deviceId = (1..16).map { "0123456789abcdef"[random.nextInt(16)] }.joinToString("")
            // any time from 1970 to 2100
            val seconds = random.nextLong(0, 4_102_444_800)
            assertEquals(oldFormattedTime(seconds), UgApiKey.formatServerTime(Instant.fromEpochSeconds(seconds)))
            assertEquals(oldApiKey(deviceId, oldFormattedTime(seconds)), newKey(deviceId, seconds))
        }
    }

    @Test
    fun keysWithLeadingZerosKeepThem() {
        // find inputs whose MD5 starts with zeros, which the old code padded back
        val random = Random(7)
        var found = 0
        while (found < 5) {
            val deviceId = random.nextLong().toULong().toString(16)
            val key = newKey(deviceId, 1_796_799_909)
            if (key.startsWith("0")) {
                assertEquals(oldApiKey(deviceId, "2026-12-09:7"), key)
                found++
            }
        }
    }

    private companion object {
        /** The key [theApiKeyIsPinned] expects, computed by the old implementation ([oldApiKey]) */
        const val PINNED_KEY = "f739ddf31fa4d0229b3b765949359818"
    }
}
