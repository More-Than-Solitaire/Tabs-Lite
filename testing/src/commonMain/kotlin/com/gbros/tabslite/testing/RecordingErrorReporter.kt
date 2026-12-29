package com.gbros.tabslite.testing

import com.gbros.tabslite.utilities.ErrorReporter
import com.gbros.tabslite.utilities.ErrorReports

/** An [ErrorReporter] that keeps what it's given, for tests to look at */
class RecordingErrorReporter : ErrorReporter {
    /** An error or warning that was reported, with the tags given with it */
    data class Report(val message: String, val tags: Map<String, String>)

    /** Every exception reported, oldest first */
    val exceptions = mutableListOf<Report>()

    /** Every warning reported, oldest first */
    val warnings = mutableListOf<Report>()

    /** The tags currently set for every report, by key */
    val tags = mutableMapOf<String, String>()

    override fun captureException(error: Throwable, tags: Map<String, String>, extras: Map<String, String>) {
        exceptions += Report(error.toString(), tags)
    }

    override fun captureWarning(message: String, tags: Map<String, String>, fingerprint: List<String>) {
        warnings += Report(message, tags)
    }

    override fun setTag(key: String, value: String) {
        tags[key] = value
    }

    override fun removeTag(key: String) {
        tags.remove(key)
    }
}

/** Runs [block] with [ErrorReports.reporter] set to a new [RecordingErrorReporter], putting the previous reporter back after */
inline fun <T> withRecordedReports(block: (RecordingErrorReporter) -> T): T {
    val recording = RecordingErrorReporter()
    val before = ErrorReports.reporter
    ErrorReports.reporter = recording
    try {
        return block(recording)
    } finally {
        ErrorReports.reporter = before
    }
}
