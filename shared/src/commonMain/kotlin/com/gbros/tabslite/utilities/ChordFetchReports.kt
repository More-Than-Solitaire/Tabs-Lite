package com.gbros.tabslite.utilities

import com.gbros.tabslite.data.chord.ChordTuning

/**
 * Reports chord shapes the app couldn't get (to Sentry on Android), so missing shapes can be
 * added to the backend. Each event is tagged with the `chord`, `instrument` and `tuning`, and
 * grouped into one issue per instrument and tuning, so an issue's `chord` tag lists the chords
 * it's missing.
 */
object ChordFetchReports {
    /**
     * The server has no shapes for [chord] in [tuning]
     */
    fun notFound(chord: String, tuning: ChordTuning) {
        capture {
            reporter().captureWarning(
                "No chord shapes on ${instrument(tuning)} in ${tuning.notes}",
                tags = mapOf("chord" to chord, "instrument" to instrument(tuning), "tuning" to tuning.notes),
                fingerprint = listOf("chord-shapes-not-found", instrument(tuning), tuning.notes),
            )
        }
    }

    /**
     * The query for [chords] in [tuning] failed. Not reported when the device is offline.
     */
    fun queryFailed(chords: List<String>, tuning: ChordTuning, ex: Exception) {
        if (ErrorReports.isExpected(ex)) return
        capture {
            reporter().captureException(
                ex,
                tags = mapOf("instrument" to instrument(tuning), "tuning" to tuning.notes),
                extras = mapOf("chords" to chords.joinToString(", ")),
            )
        }
    }

    /**
     * The shapes document [documentId] in [tuning] couldn't be read
     */
    fun unreadable(documentId: String, tuning: ChordTuning, ex: Exception) {
        capture {
            reporter().captureException(
                ex,
                tags = mapOf("instrument" to instrument(tuning), "tuning" to tuning.notes),
                extras = mapOf("document" to documentId),
            )
        }
    }

    private fun instrument(tuning: ChordTuning): String = tuning.instrument.firestoreId ?: tuning.instrument.name

    private fun reporter(): ErrorReporter = ErrorReports.reporter

    private fun capture(report: () -> Unit) = ErrorReports.capture(report)
}
