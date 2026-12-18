package com.gbros.tabslite.data.cast

import com.gbros.tabslite.utilities.ErrorReporter
import com.gbros.tabslite.utilities.ErrorReports

/** An [ErrorReporter] that records the tags set and removed on it, and drops reports */
internal class RecordingTags : ErrorReporter {
    /** The tags currently set, by key */
    val tags = mutableMapOf<String, String>()

    override fun captureException(error: Throwable, tags: Map<String, String>, extras: Map<String, String>) = Unit
    override fun captureWarning(message: String, tags: Map<String, String>, fingerprint: List<String>) = Unit

    override fun setTag(key: String, value: String) {
        tags[key] = value
    }

    override fun removeTag(key: String) {
        tags.remove(key)
    }
}

/** Runs [block] with [ErrorReports.reporter] set to a new [RecordingTags], putting the previous reporter back after */
internal inline fun <T> withRecordedTags(block: (RecordingTags) -> T): T {
    val recording = RecordingTags()
    val before = ErrorReports.reporter
    ErrorReports.reporter = recording
    try {
        return block(recording)
    } finally {
        ErrorReports.reporter = before
    }
}
