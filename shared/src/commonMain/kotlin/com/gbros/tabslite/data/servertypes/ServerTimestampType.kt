package com.gbros.tabslite.data.servertypes

import kotlinx.serialization.Serializable
import kotlin.time.Instant

@Serializable
class ServerTimestampType(var timestamp: Long = 0) {
    /**
     * The server's time; [timestamp] is in seconds since the epoch
     */
    fun getServerTime(): Instant = Instant.fromEpochSeconds(timestamp)
}
