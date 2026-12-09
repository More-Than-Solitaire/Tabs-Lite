package com.gbros.tabslite.utilities

import com.gbros.tabslite.data.chord.ChordTuning
import io.sentry.Sentry
import io.sentry.SentryLevel

/**
 * Reports to Sentry chord shapes the app couldn't get, so missing shapes can be added to the
 * backend. Each event is tagged with the `chord`, `instrument` and `tuning`, and grouped into one
 * issue per instrument and tuning, so an issue's `chord` tag lists the chords it's missing.
 */
object ChordFetchReports {
    /**
     * The server has no shapes for [chord] in [tuning]
     */
    fun notFound(chord: String, tuning: ChordTuning) {
        capture {
            Sentry.captureMessage("No chord shapes on ${instrument(tuning)} in ${tuning.notes}", SentryLevel.WARNING) { scope ->
                scope.setTag("chord", chord)
                scope.setTag("instrument", instrument(tuning))
                scope.setTag("tuning", tuning.notes)
                scope.setFingerprint(listOf("chord-shapes-not-found", instrument(tuning), tuning.notes))
            }
        }
    }

    /**
     * The query for [chords] in [tuning] failed. Not reported when the device is offline.
     */
    fun queryFailed(chords: List<String>, tuning: ChordTuning, ex: Exception) {
        if (ErrorReports.isExpected(ex)) return
        capture {
            Sentry.captureException(ex) { scope ->
                scope.setTag("instrument", instrument(tuning))
                scope.setTag("tuning", tuning.notes)
                scope.setExtra("chords", chords.joinToString(", "))
            }
        }
    }

    /**
     * The shapes document [documentId] in [tuning] couldn't be read
     */
    fun unreadable(documentId: String, tuning: ChordTuning, ex: Exception) {
        capture {
            Sentry.captureException(ex) { scope ->
                scope.setTag("instrument", instrument(tuning))
                scope.setTag("tuning", tuning.notes)
                scope.setExtra("document", documentId)
            }
        }
    }

    private fun instrument(tuning: ChordTuning): String = tuning.instrument.firestoreId ?: tuning.instrument.name

    private inline fun capture(report: () -> Unit) = ErrorReports.capture(report)
}
