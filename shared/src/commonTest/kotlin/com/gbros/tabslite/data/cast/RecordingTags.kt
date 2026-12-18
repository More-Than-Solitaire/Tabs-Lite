package com.gbros.tabslite.data.cast

import com.gbros.tabslite.utilities.ErrorReporter
import com.gbros.tabslite.utilities.ErrorReports

internal class RecordingTags : ErrorReporter {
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
