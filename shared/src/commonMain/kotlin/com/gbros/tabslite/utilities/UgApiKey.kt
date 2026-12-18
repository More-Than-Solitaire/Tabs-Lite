package com.gbros.tabslite.utilities

import kotlinx.datetime.LocalDateTime
import kotlinx.datetime.TimeZone
import kotlinx.datetime.format
import kotlinx.datetime.format.Padding
import kotlinx.datetime.format.char
import kotlinx.datetime.toLocalDateTime
import org.kotlincrypto.hash.md.MD5
import kotlin.time.Instant

/** UG checks the API key, so it must stay byte-for-byte what the official app sends. */
internal object UgApiKey {
    private val SERVER_HOUR = LocalDateTime.Format {
        year()
        char('-')
        monthNumber()
        char('-')
        day()
        char(':')
        hour(Padding.NONE)
    }

    fun formatServerTime(serverTime: Instant): String = serverTime.toLocalDateTime(TimeZone.UTC).format(SERVER_HOUR)

    /** [formattedServerTime] comes from [formatServerTime]. */
    fun apiKey(deviceId: String, formattedServerTime: String): String =
        MD5().digest("$deviceId${formattedServerTime}createLog()".encodeToByteArray()).toHexString()
}
