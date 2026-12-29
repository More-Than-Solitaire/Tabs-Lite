package com.gbros.tabslite.data.firebase

/** A [FirestoreBridge] that answers right away from [documents] and [queryResult], or the errors set, and records what was asked */
internal class FakeFirestoreBridge : FirestoreBridge {
    /** Documents by path, which reads and transactions see; only [runTransaction] writes to it */
    val documents = mutableMapOf<String, Map<String, Any?>>()
    /** What each query and query listener gets for its query */
    var queryResult: (FirestoreQuery) -> FirestoreQuerySnapshot = { FirestoreQuerySnapshot(emptyList(), isFromCache = false) }
    /** If set, [getQuery] fails with it */
    var queryError: FirebaseBridgeError? = null
    /** If set, [getDocument] fails with it */
    var documentError: FirebaseBridgeError? = null
    /** If set, [setDocument] fails with it (after recording the write) */
    var writeError: FirebaseBridgeError? = null
    /** If set, [updateDocument] and [commitBatch] fail with it (after recording the writes) */
    var changeError: FirebaseBridgeError? = null
    /** Each [getDocument] call's path and whether it was server-only, in order */
    val reads = mutableListOf<Pair<String, Boolean>>()
    /** Each [getQuery] call's query and whether it was server-only, in order */
    val queries = mutableListOf<Pair<FirestoreQuery, Boolean>>()
    /** Each [setDocument] call's path, fields and merge flag, in order */
    val sets = mutableListOf<Triple<String, Map<String, Any?>, Boolean>>()
    /** Each [updateDocument] call's path and fields, in order */
    val updates = mutableListOf<Pair<String, Map<String, Any?>>>()
    /** The path of each [deleteDocument] call, in order */
    val deletes = mutableListOf<String>()
    /** The latest [listenDocument] callback for each path */
    val documentListeners = mutableMapOf<String, FirestoreDocumentCallback>()
    /** Each [listenQuery] call's query and whether it asked for metadata changes, in order */
    val queryListeners = mutableListOf<Pair<FirestoreQuery, Boolean>>()
    /** How many listeners have been removed */
    var removedListeners = 0
    /** The number in the next ID [autoId] gives out */
    private var nextId = 0

    override fun autoId(collectionPath: String): String = "id${nextId++}"

    override fun getDocument(path: String, serverOnly: Boolean, callback: FirestoreDocumentCallback) {
        reads += path to serverOnly
        documentError?.let { return callback.onError(it) }
        callback.onDocument(documents[path]?.let { FirestoreDocument(path.substringAfterLast('/'), it) })
    }

    override fun getQuery(query: FirestoreQuery, serverOnly: Boolean, callback: FirestoreQueryCallback) {
        queries += query to serverOnly
        queryError?.let { return callback.onError(it) }
        callback.onSnapshot(queryResult(query))
    }

    override fun setDocument(path: String, fields: Map<String, Any?>, merge: Boolean, callback: FirestoreWriteCallback) {
        sets += Triple(path, fields, merge)
        writeError?.let { return callback.onError(it) }
        callback.onDone()
    }

    override fun updateDocument(path: String, fields: Map<String, Any?>, callback: FirestoreWriteCallback) {
        updates += path to fields
        changeError?.let { return callback.onError(it) }
        callback.onDone()
    }

    override fun deleteDocument(path: String, callback: FirestoreWriteCallback) {
        deletes += path
        callback.onDone()
    }

    /** The writes of each [commitBatch] call, in order */
    val batches = mutableListOf<List<FirestoreWrite>>()

    override fun commitBatch(writes: List<FirestoreWrite>, callback: FirestoreWriteCallback) {
        batches += writes
        changeError?.let { return callback.onError(it) }
        callback.onDone()
    }

    override fun listenDocument(path: String, callback: FirestoreDocumentCallback): FirestoreListener {
        documentListeners[path] = callback
        return object : FirestoreListener {
            override fun remove() {
                removedListeners++
            }
        }
    }

    override fun listenQuery(query: FirestoreQuery, includeMetadataChanges: Boolean, callback: FirestoreQueryCallback): FirestoreListener {
        queryListeners += query to includeMetadataChanges
        callback.onSnapshot(queryResult(query))
        return object : FirestoreListener {
            override fun remove() {
                removedListeners++
            }
        }
    }

    override fun runTransaction(path: String, update: FirestoreTransactionUpdate, callback: FirestoreTransactionCallback) {
        val write = update.update(documents[path]?.let { FirestoreDocument(path.substringAfterLast('/'), it) })
        write.merge?.let { documents[path] = documents[path].orEmpty() + it }
        callback.onResult(write.result)
    }
}
