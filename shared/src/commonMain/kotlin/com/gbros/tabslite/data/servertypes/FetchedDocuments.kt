package com.gbros.tabslite.data.servertypes

import com.gbros.tabslite.data.chord.ChordTuning
import com.gbros.tabslite.data.chord.ChordVariation
import com.gbros.tabslite.data.firebase.FirestoreDocument
import com.gbros.tabslite.data.tab.Tab
import com.gbros.tabslite.utilities.AppLog
import com.gbros.tabslite.utilities.ChordFetchReports
import com.gbros.tabslite.utilities.ErrorReports

/**
 * Reads the documents a backend fetched, so they're read the same way whether they came from
 * Firestore ([com.gbros.tabslite.data.firebase.BridgedTabsBackend]) or from tabslite.com's API
 * ([com.gbros.tabslite.data.proxy.ProxyTabsBackend]), which serves the same fields.
 */
internal object FetchedDocuments {
    /**
     * Read a `songs` document. A field that's missing or of the wrong type keeps its default.
     */
    fun song(fields: Map<String, Any?>): SongRequestType {
        fun string(name: String): String = fields[name] as? String ?: ""
        fun int(name: String): Int = (fields[name] as? Number)?.toInt() ?: 0
        return SongRequestType(
            song_id = string("song_id"),
            song_name = string("song_name"),
            artist_name = string("artist_name"),
            artist_id = string("artist_id"),
            song_genre = string("song_genre"),
            total_votes = int("total_votes"),
            versions_count = int("versions_count"),
            status = fields["status"] as? String ?: "pending",
            created_by = string("created_by"),
        )
    }

    /**
     * The tabs in [documents] that can be read and have content. The rest are logged or reported
     * and left out.
     *
     * @param what how the tabs were asked for, for the report
     */
    fun tabsWithContent(documents: List<FirestoreDocument>, what: String, logTag: String): List<Tab> = documents.mapNotNull { document ->
        try {
            TabRequestTypeFields.tab(document.fields).toTab().takeIf { it.content.isNotBlank() }
                ?: null.also { AppLog.w(logTag, "Fetched tab ${document.id} has blank content. Skipping.") }
        } catch (ex: Exception) {
            ErrorReports.unexpected(logTag, "Error processing a tab document (${document.id}) $what", ex, "tab.parse", mapOf("tab_id" to document.id))
            null
        }
    }

    /**
     * The fingerings in chord shape [documents], by chord name. Documents that can't be read are
     * reported and left out, and so is each chord in [fetched] that has no document.
     *
     * @param fetched the chords whose request succeeded, found or not
     * @param tabId the tab the chords are on, if any, so the reports name it
     */
    fun chordVariations(
        documents: List<FirestoreDocument>,
        fetched: Set<String>,
        tuning: ChordTuning,
        tabId: String?,
        logTag: String,
    ): Map<String, List<ChordVariation>> {
        val result = mutableMapOf<String, List<ChordVariation>>()
        for (document in documents) {
            try {
                val chord = TabRequestTypeFields.chord(document.fields)
                result[chord.chord] = chord.variations.map { variation -> variation.toChordVariation(chord.chord, tuning) }
            } catch (ex: Exception) {
                AppLog.e(logTag, "Failed to fetch chord variation for '${document.id}'.", ex)
                ChordFetchReports.unreadable(document.id, tuning, tabId, ex)
            }
        }

        // the server has no shapes for these chords in this tuning; they're fetched again next time
        val notFound = fetched.filter { it !in result }
        if (notFound.isNotEmpty()) {
            AppLog.w(logTag, "No chord variations for $notFound on ${tuning.instrument} in ${tuning.notes} (tab $tabId)")
            notFound.forEach { ChordFetchReports.notFound(it, tuning, tabId) }
        }
        return result
    }
}
