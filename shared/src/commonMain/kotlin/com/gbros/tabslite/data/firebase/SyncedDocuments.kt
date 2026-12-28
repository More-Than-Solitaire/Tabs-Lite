package com.gbros.tabslite.data.firebase

import com.gbros.tabslite.data.sync.RemotePlaylistStore
import com.gbros.tabslite.data.sync.RemotePlaylists
import com.gbros.tabslite.utilities.ErrorReports
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow

/** What log messages of this file are under */
private const val LOG_TAG = "SyncedDocuments"
/** The transaction result when [mergeIfUnchanged] wrote its fields */
private const val WRITTEN = "written"
/** The transaction result when [mergeIfUnchanged] found the document changed and wrote nothing */
private const val CONFLICT = "conflict"

/**
 * The documents [query] finds, whenever they change; [what] they are ("playlist") is for reports. Fails if the listener does. With as many as
 * the query's limit it sends nothing more, as there may be others.
 */
internal fun FirestoreBridge.observeSynced(query: FirestoreQuery, what: String): Flow<RemotePlaylistStore.Snapshot> = callbackFlow {
    var listener: FirestoreListener? = null
    var stopped = false
    // so the switch from cached to server data is seen even when the documents didn't change
    listener = listenQuery(
        query,
        includeMetadataChanges = true,
        object : FirestoreQueryCallback {
            override fun onSnapshot(snapshot: FirestoreQuerySnapshot) {
                if (stopped) return
                if (!snapshot.isFromCache && snapshot.documents.size >= query.limit) {
                    // documents past the limit would look like ones the account doesn't have, and
                    // be uploaded again: stop, as the website does, and send nothing more
                    stopped = true
                    listener?.remove()
                    listener = null
                    ErrorReports.problem(LOG_TAG, "Too many ${what}s to sync (${snapshot.documents.size})", what = "$what.listen")
                    return
                }
                val documents = snapshot.documents.map { RemotePlaylistStore.Document(it.id, it.fields) }
                trySend(RemotePlaylistStore.Snapshot(documents, snapshot.isFromCache))
            }

            override fun onError(error: FirebaseBridgeError) {
                // fail the flow, so whoever collects it (the syncer) retries
                val ex = FirebaseBridgeException(error.code, error.message)
                ErrorReports.unexpected(LOG_TAG, "Couldn't load synced ${what}s (${error.code})", ex, what = "$what.listen")
                close(ex)
            }
        },
    )
    // a listener can answer before it's returned
    if (stopped) {
        listener?.remove()
        listener = null
    }
    awaitClose { listener?.remove() }
}

/** Merges [fields] and the server's time into the document at [path] if [unchanged] accepts what's there now, as [RemotePlaylistStore.mergeIfUnchanged] does */
internal suspend fun FirestoreBridge.mergeIfUnchanged(path: String, fields: Map<String, Any>, unchanged: (current: Map<String, Any?>?) -> Boolean): Boolean = firestoreCall {
    val result = transaction(path) { current ->
        if (unchanged(current?.fields)) FirestoreTransactionWrite(merge = fields.withServerUpdateTime(), result = WRITTEN)
        else FirestoreTransactionWrite(merge = null, result = CONFLICT)
    }
    result == WRITTEN
}

/** These fields plus the server's time as [RemotePlaylists.UPDATED_AT_FIELD] */
internal fun Map<String, Any>.withServerUpdateTime(): Map<String, Any?> = this + (RemotePlaylists.UPDATED_AT_FIELD to FirestoreFieldValue.ServerTimestamp)
