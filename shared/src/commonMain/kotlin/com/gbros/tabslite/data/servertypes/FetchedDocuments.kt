package com.gbros.tabslite.data.servertypes

import com.gbros.tabslite.data.chord.ChordTuning
import com.gbros.tabslite.data.chord.ChordVariation
import com.gbros.tabslite.data.firebase.FirestoreDocument
import com.gbros.tabslite.data.tab.Tab
import com.gbros.tabslite.utilities.AppLog
import com.gbros.tabslite.utilities.ChordFetchReports
import com.gbros.tabslite.utilities.ErrorReports
import com.gbros.tabslite.utilities.TabsBackend.TabFetchException

/** So fetched documents are read the same way from Firestore or tabslite.com's API, which serves the same fields. */
internal object FetchedDocuments {
    /** A field that's missing or of the wrong type keeps its default. */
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

    /** The tabs in [documents], which has at least one; unreadable ones are reported and left out. Throws [TabFetchException] if none can be read. */
    fun tabs(documents: List<FirestoreDocument>, what: String, logTag: String): List<Tab> {
        val tabs = documents.mapNotNull { document ->
            try {
                TabRequestTypeFields.tab(document.fields).toTab()
            } catch (ex: Exception) {
                ErrorReports.unexpected(logTag, "Error processing a tab document (${document.id}) $what", ex, "tab.parse", mapOf("tab_id" to document.id))
                null
            }
        }
        if (tabs.isEmpty()) throw TabFetchException("Error parsing tabs $what (${documents.joinToString { it.id }})")
        return tabs
    }

    /** Unreadable tabs and tabs with blank content are logged or reported and left out. */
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
     * Each chord in [fetched] (those whose request succeeded, found or not) with no document has an
     * empty list; documents that can't be read are reported and left out.
     */
    fun chordVariations(
        documents: List<FirestoreDocument>,
        fetched: Set<String>,
        tuning: ChordTuning,
        tabId: String?,
        logTag: String,
    ): Map<String, List<ChordVariation>> {
        val result = fetched.associateWith { emptyList<ChordVariation>() }.toMutableMap()
        for (document in documents) {
            try {
                val chord = TabRequestTypeFields.chord(document.fields)
                result[chord.chord] = chord.variations.map { variation -> variation.toChordVariation(chord.chord, tuning) }
            } catch (ex: Exception) {
                AppLog.e(logTag, "Failed to fetch chord variation for '${document.id}'.", ex)
                ChordFetchReports.unreadable(document.id, tuning, tabId, ex)
                (document.fields["chord"] as? String)?.let { result.remove(it) }
            }
        }
        return result
    }
}
