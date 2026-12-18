package com.gbros.tabslite.data.servertypes

import kotlinx.serialization.Serializable
import kotlin.time.Instant

/** UG's response to the hello handshake, giving the server's time */
@Serializable
class ServerTimestampType(var timestamp: Long = 0) {
    /** [timestamp] is in seconds since the epoch */
    fun getServerTime(): Instant = Instant.fromEpochSeconds(timestamp)
}
