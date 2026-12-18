package com.gbros.tabslite.utilities

import com.gbros.tabslite.data.chord.ChordTuning

/**
 * Reports chord shapes the app couldn't get, grouped into one issue per instrument and tuning so an
 * issue's `chord` tag lists the chords it's missing.
 */
object ChordFetchReports {
    /** [tabId] is null if the chord isn't on a tab. */
    fun notFound(chord: String, tuning: ChordTuning, tabId: String?) {
        ErrorReports.capture {
            ErrorReports.reporter.captureWarning(
                "No chord shapes on ${instrument(tuning)} in ${tuning.notes}",
                tags = tags(tuning, tabId) + ("chord" to chord),
                fingerprint = listOf("chord-shapes-not-found", instrument(tuning), tuning.notes),
            )
        }
    }

    fun queryFailed(chords: List<String>, tuning: ChordTuning, tabId: String?, ex: Exception) {
        if (ErrorReports.isExpected(ex)) return
        ErrorReports.capture {
            ErrorReports.reporter.captureException(
                ex,
                tags = tags(tuning, tabId),
                extras = mapOf("chords" to chords.joinToString(", ")),
            )
        }
    }

    fun unreadable(documentId: String, tuning: ChordTuning, tabId: String?, ex: Exception) {
        ErrorReports.capture {
            ErrorReports.reporter.captureException(
                ex,
                tags = tags(tuning, tabId),
                extras = mapOf("document" to documentId),
            )
        }
    }

    private fun tags(tuning: ChordTuning, tabId: String?): Map<String, String> =
        mapOf("instrument" to instrument(tuning), "tuning" to tuning.notes) + listOfNotNull(tabId?.let { "tab_id" to it })

    private fun instrument(tuning: ChordTuning): String = tuning.instrument.firestoreId ?: tuning.instrument.name
}
