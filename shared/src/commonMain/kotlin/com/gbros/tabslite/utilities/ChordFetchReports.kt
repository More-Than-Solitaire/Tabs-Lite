package com.gbros.tabslite.utilities

import com.gbros.tabslite.data.chord.ChordTuning

/**
 * Reports chord shapes the app couldn't get (to Sentry on Android), so missing shapes can be
 * added to the backend. Each event is tagged with the `chord`, `instrument`, `tuning` and the
 * `tab_id` of the tab it was on (so it can be reproduced), and grouped into one issue per
 * instrument and tuning, so an issue's `chord` tag lists the chords it's missing.
 */
object ChordFetchReports {
    /**
     * The server has no shapes for [chord] in [tuning], on the tab [tabId] (null if not on a tab)
     */
    fun notFound(chord: String, tuning: ChordTuning, tabId: String?) {
        capture {
            reporter().captureWarning(
                "No chord shapes on ${instrument(tuning)} in ${tuning.notes}",
                tags = tags(tuning, tabId) + ("chord" to chord),
                fingerprint = listOf("chord-shapes-not-found", instrument(tuning), tuning.notes),
            )
        }
    }

    /**
     * The query for [chords] in [tuning], on the tab [tabId], failed. Not reported when the
     * device is offline.
     */
    fun queryFailed(chords: List<String>, tuning: ChordTuning, tabId: String?, ex: Exception) {
        if (ErrorReports.isExpected(ex)) return
        capture {
            reporter().captureException(
                ex,
                tags = tags(tuning, tabId),
                extras = mapOf("chords" to chords.joinToString(", ")),
            )
        }
    }

    /**
     * The shapes document [documentId] in [tuning], fetched for the tab [tabId], couldn't be read
     */
    fun unreadable(documentId: String, tuning: ChordTuning, tabId: String?, ex: Exception) {
        capture {
            reporter().captureException(
                ex,
                tags = tags(tuning, tabId),
                extras = mapOf("document" to documentId),
            )
        }
    }

    private fun tags(tuning: ChordTuning, tabId: String?): Map<String, String> =
        mapOf("instrument" to instrument(tuning), "tuning" to tuning.notes) + listOfNotNull(tabId?.let { "tab_id" to it })

    private fun instrument(tuning: ChordTuning): String = tuning.instrument.firestoreId ?: tuning.instrument.name

    private fun reporter(): ErrorReporter = ErrorReports.reporter

    private fun capture(report: () -> Unit) = ErrorReports.capture(report)
}
