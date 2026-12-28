package com.gbros.tabslite.ui.common

import android.icu.text.RelativeDateTimeFormatter
import android.icu.text.RelativeDateTimeFormatter.Direction
import android.icu.text.RelativeDateTimeFormatter.RelativeUnit
import android.text.format.DateUtils
import androidx.compose.runtime.Composable
import androidx.compose.ui.platform.LocalConfiguration
import java.util.Locale
import kotlin.math.min

/** How long ago [at] (in ms since the epoch) was, as "2 hours ago", or its date after a week */
@Composable
fun relativeTime(at: Long): String {
    LocalConfiguration.current  // in another language once that changes
    return relativeTime(at, System.currentTimeMillis())
}

/** How long before [now] [at] was, as "2 hours ago", or its date after a week */
private fun relativeTime(at: Long, now: Long): String =
    // never "in 0 minutes" or "0 minutes ago"
    DateUtils.getRelativeTimeSpanString(min(at, now - DateUtils.MINUTE_IN_MILLIS), now, DateUtils.MINUTE_IN_MILLIS).toString()

/** How long ago [at] (in ms since the epoch) was, as "2 hours ago" or "3 months ago" */
@Composable
fun longAgo(at: Long): String {
    LocalConfiguration.current  // in another language once that changes
    return longAgo(at, System.currentTimeMillis())
}

/** How long before [now] [at] was, as "2 hours ago" or "3 months ago"; both in ms since the epoch */
internal fun longAgo(at: Long, now: Long): String {
    val days = (now - at) / DateUtils.DAY_IN_MILLIS
    val (count, unit) = when {
        days < 7 -> return relativeTime(at, now)
        days < 30 -> days / 7 to RelativeUnit.WEEKS
        // 360 days are not yet a year
        days < 365 -> min(days / 30, 11) to RelativeUnit.MONTHS
        else -> days / 365 to RelativeUnit.YEARS
    }
    return RelativeDateTimeFormatter.getInstance(Locale.getDefault()).format(count.toDouble(), Direction.LAST, unit)
}
