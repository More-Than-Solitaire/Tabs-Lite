package com.gbros.tabslite.data.servertypes

import com.gbros.tabslite.data.chord.ChordTuning
import com.gbros.tabslite.data.chord.ChordVariation
import com.gbros.tabslite.data.firebase.FirestoreDocument
import com.gbros.tabslite.data.tab.Tab
import com.gbros.tabslite.utilities.AppLog
import com.gbros.tabslite.utilities.ChordFetchReports
import com.gbros.tabslite.utilities.ErrorReports
import com.gbros.tabslite.utilities.TabsBackend.NoInternetException
import com.gbros.tabslite.utilities.TabsBackend.TabFetchException
import kotlin.coroutines.cancellation.CancellationException

/** So documents are fetched and read the same way from Firestore or tabslite.com's API, which serves the same fields. */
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

    /**
     * The tabs [request] returns, leaving out ones that can't be parsed or have blank content; throws [NoInternetException]
     * offline, and [TabFetchException], naming [what] was fetched from which [source], if the request fails
     */
    suspend fun fetchTabsWithContent(what: String, source: String, logTag: String, request: suspend () -> List<FirestoreDocument>): List<Tab> {
        val documents = try {
            request()
        } catch (ex: CancellationException) {
            throw ex
        } catch (ex: NoInternetException) {
            throw ex
        } catch (ex: Exception) {
            throw TabFetchException("Error fetching tabs $what from $source.", ex)
        }
        return tabsWithContent(documents, what, logTag)
    }

    /** Unreadable tabs and tabs with blank content are logged or reported and left out. */
    private fun tabsWithContent(documents: List<FirestoreDocument>, what: String, logTag: String): List<Tab> = documents.mapNotNull { document ->
        try {
            TabRequestTypeFields.tab(document.fields).toTab().takeIf { it.content.isNotBlank() }
                ?: null.also { AppLog.w(logTag, "Fetched tab ${document.id} has blank content. Skipping.") }
        } catch (ex: Exception) {
            ErrorReports.unexpected(logTag, "Error processing a tab document (${document.id}) $what", ex, "tab.parse", mapOf("tab_id" to document.id))
            null
        }
    }

    /**
     * The shapes of [names], which [request] fetches at most [chunkSize] at a time from an instrument's Firestore ID. A chord
     * without any has an empty list, as do the [unrequestable] ones; those whose request failed are reported and left out.
     */
    suspend fun fetchChordVariations(
        names: List<String>,
        chunkSize: Int,
        tuning: ChordTuning,
        tabId: String?,
        logTag: String,
        unrequestable: Set<String> = emptySet(),
        request: suspend (instrumentId: String, names: List<String>) -> List<FirestoreDocument>,
    ): Map<String, List<ChordVariation>> {
        // piano chords are generated locally (PianoChord), so they have no Firestore id
        val instrumentId = tuning.instrument.firestoreId ?: return emptyMap()
        val fetched = unrequestable.toMutableSet() // found or not
        val documents = names.distinct().chunked(chunkSize).flatMap { chunk ->
            try {
                request(instrumentId, chunk).also { fetched += chunk }
            } catch (ex: CancellationException) {
                throw ex
            } catch (ex: Exception) {
                AppLog.w(logTag, "Failed to fetch chord variations for $chunk.", ex)
                ChordFetchReports.queryFailed(chunk, tuning, tabId, ex)
                emptyList()
            }
        }
        return chordVariations(documents, fetched, tuning, tabId, logTag)
    }

    /**
     * Each chord in [fetched] (those whose request succeeded, found or not) with no document has an
     * empty list; documents that can't be read are reported and left out.
     */
    private fun chordVariations(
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
