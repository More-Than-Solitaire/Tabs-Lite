package com.gbros.tabslite.data.firebase

/**
 * A Firestore that answers right away from [documents], [queryResult] and [queryError], and records
 * what was asked
 */
internal class FakeFirestoreBridge : FirestoreBridge {
    val documents = mutableMapOf<String, Map<String, Any?>>()
    var queryResult: (FirestoreQuery) -> FirestoreQuerySnapshot = { FirestoreQuerySnapshot(emptyList(), isFromCache = false) }
    var queryError: FirebaseBridgeError? = null
    var documentError: FirebaseBridgeError? = null
    var writeError: FirebaseBridgeError? = null
    val queries = mutableListOf<Pair<FirestoreQuery, Boolean>>()
    val sets = mutableListOf<Triple<String, Map<String, Any?>, Boolean>>()
    val updates = mutableListOf<Pair<String, Map<String, Any?>>>()
    val deletes = mutableListOf<String>()
    val documentListeners = mutableMapOf<String, FirestoreDocumentCallback>()
    val queryListeners = mutableListOf<Pair<FirestoreQuery, Boolean>>()
    var removedListeners = 0
    private var nextId = 0

    override fun autoId(collectionPath: String): String = "id${nextId++}"

    override fun getDocument(path: String, serverOnly: Boolean, callback: FirestoreDocumentCallback) {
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
        callback.onDone()
    }

    override fun deleteDocument(path: String, callback: FirestoreWriteCallback) {
        deletes += path
        callback.onDone()
    }

    val batches = mutableListOf<List<FirestoreWrite>>()

    override fun commitBatch(writes: List<FirestoreWrite>, callback: FirestoreWriteCallback) {
        batches += writes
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
