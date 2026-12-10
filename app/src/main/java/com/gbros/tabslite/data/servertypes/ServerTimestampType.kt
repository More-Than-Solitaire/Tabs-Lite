package com.gbros.tabslite.data.servertypes

import kotlin.time.Instant

class ServerTimestampType(var timestamp: Long) {
    /**
     * The server's time; [timestamp] is in seconds since the epoch
     */
    fun getServerTime(): Instant = Instant.fromEpochSeconds(timestamp)
}
