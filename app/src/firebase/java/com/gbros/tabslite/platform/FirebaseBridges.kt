package com.gbros.tabslite.platform

import com.gbros.tabslite.data.firebase.FirebaseBridgeError
import com.gbros.tabslite.data.firebase.FirestoreBridge
import com.gbros.tabslite.data.firebase.FirestoreDocument
import com.gbros.tabslite.data.firebase.FirestoreDocumentCallback
import com.gbros.tabslite.data.firebase.FirestoreFieldValue
import com.gbros.tabslite.data.firebase.FirestoreFilter
import com.gbros.tabslite.data.firebase.FirestoreListener
import com.gbros.tabslite.data.firebase.FirestoreQuery
import com.gbros.tabslite.data.firebase.FirestoreQueryCallback
import com.gbros.tabslite.data.firebase.FirestoreQuerySnapshot
import com.gbros.tabslite.data.firebase.FirestoreTransactionCallback
import com.gbros.tabslite.data.firebase.FirestoreTransactionUpdate
import com.gbros.tabslite.data.firebase.FirestoreWrite
import com.gbros.tabslite.data.firebase.FirestoreWriteCallback
import com.gbros.tabslite.data.firebase.FunctionsBridge
import com.gbros.tabslite.data.firebase.FunctionsCallback
import com.gbros.tabslite.utilities.AppLog
import com.gbros.tabslite.utilities.NetworkErrors
import com.gbros.tabslite.utilities.TAG
import com.google.android.gms.tasks.Task
import com.google.firebase.Firebase
import com.google.firebase.Timestamp
import com.google.firebase.firestore.DocumentSnapshot
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.Filter
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.FirebaseFirestoreException
import com.google.firebase.firestore.FirebaseFirestoreSettings
import com.google.firebase.firestore.MemoryCacheSettings
import com.google.firebase.firestore.MetadataChanges
import com.google.firebase.firestore.Query
import com.google.firebase.firestore.QuerySnapshot
import com.google.firebase.firestore.SetOptions
import com.google.firebase.firestore.Source
import com.google.firebase.firestore.firestore
import com.google.firebase.functions.FirebaseFunctionsException
import com.google.firebase.functions.functions
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.asExecutor
import java.util.Date

/**
 * [FirestoreBridge] over the Firebase Android SDK: runs the queries and writes the shared code builds, converting
 * values between the bridge's plain ones and Firestore's. Firestore is only touched once a method is called.
 */
class FirebaseFirestoreBridge(
    /** Gets the Firestore to use, by default the app's own */
    private val firestore: () -> FirebaseFirestore = { Firebase.firestore },
) : FirestoreBridge {
    /** Firestore, got on each use so nothing touches it before a method is called */
    private val db: FirebaseFirestore get() = firestore()

    override fun autoId(collectionPath: String): String = db.collection(collectionPath).document().id

    override fun getDocument(path: String, serverOnly: Boolean, callback: FirestoreDocumentCallback) {
        guarded(callback::onError) {
            db.document(path).get(source(serverOnly))
                .addOnSuccessListener { snapshot -> callback.onDocument(snapshot.toDocument()) }
                .addOnFailureListener { error -> callback.onError(error.toBridgeError()) }
        }
    }

    override fun getQuery(query: FirestoreQuery, serverOnly: Boolean, callback: FirestoreQueryCallback) {
        guarded(callback::onError) {
            query.toFirestore(db).get(source(serverOnly))
                .addOnSuccessListener { snapshot -> callback.onSnapshot(snapshot.toSnapshot()) }
                .addOnFailureListener { error -> callback.onError(error.toBridgeError()) }
        }
    }

    override fun setDocument(path: String, fields: Map<String, Any?>, merge: Boolean, callback: FirestoreWriteCallback) {
        guarded(callback::onError) {
            val data = fields.toFirestoreFields()
            val document = db.document(path)
            (if (merge) document.set(data, SetOptions.merge()) else document.set(data)).then(callback)
        }
    }

    override fun updateDocument(path: String, fields: Map<String, Any?>, callback: FirestoreWriteCallback) {
        guarded(callback::onError) { db.document(path).update(fields.toFirestoreFields()).then(callback) }
    }

    override fun deleteDocument(path: String, callback: FirestoreWriteCallback) {
        guarded(callback::onError) { db.document(path).delete().then(callback) }
    }

    override fun commitBatch(writes: List<FirestoreWrite>, callback: FirestoreWriteCallback) {
        guarded(callback::onError) {
            val db = db
            val batch = db.batch()
            for (write in writes) {
                when (write) {
                    is FirestoreWrite.Set -> {
                        val document = db.document(write.path)
                        val data = write.fields.toFirestoreFields()
                        if (write.merge) batch.set(document, data, SetOptions.merge()) else batch.set(document, data)
                    }
                    is FirestoreWrite.Update -> batch.update(db.document(write.path), write.fields.toFirestoreFields())
                    is FirestoreWrite.Delete -> batch.delete(db.document(write.path))
                }
            }
            batch.commit().then(callback)
        }
    }

    override fun listenDocument(path: String, callback: FirestoreDocumentCallback): FirestoreListener = listening(callback::onError) {
        db.document(path).addSnapshotListener { snapshot, error ->
            when {
                error != null -> callback.onError(error.toBridgeError())
                snapshot != null -> callback.onDocument(snapshot.toDocument())
            }
        }
    }

    override fun listenQuery(query: FirestoreQuery, includeMetadataChanges: Boolean, callback: FirestoreQueryCallback): FirestoreListener =
        listening(callback::onError) {
            val metadata = if (includeMetadataChanges) MetadataChanges.INCLUDE else MetadataChanges.EXCLUDE
            query.toFirestore(db).addSnapshotListener(metadata) { snapshot, error ->
                when {
                    error != null -> callback.onError(error.toBridgeError())
                    snapshot != null -> callback.onSnapshot(snapshot.toSnapshot())
                }
            }
        }

    override fun runTransaction(path: String, update: FirestoreTransactionUpdate, callback: FirestoreTransactionCallback) {
        guarded(callback::onError) {
            val db = db
            val reference = db.document(path)
            db.runTransaction { transaction ->
                val write = update.update(transaction.get(reference).toDocument())
                write.merge?.let { fields -> transaction.set(reference, fields.toFirestoreFields(), SetOptions.merge()) }
                write.result
            }
                .addOnSuccessListener { result -> callback.onResult(result) }
                .addOnFailureListener { error -> callback.onError(error.toBridgeError()) }
        }
    }

    /**
     * Keeps Firestore's cache in memory, for when storage is full (Firestore stops the app when it can't write its
     * disk cache). Only works before Firestore is first used.
     */
    fun keepCacheInMemory() {
        try {
            val db = db
            db.firestoreSettings = FirebaseFirestoreSettings.Builder(db.firestoreSettings)
                .setLocalCacheSettings(MemoryCacheSettings.newBuilder().build())
                .build()
        } catch (ex: IllegalStateException) {
            AppLog.w(TAG, "Firestore was already used, so its cache stays on disk", ex)
        }
    }

    /** Where a read comes from: the server only, or the SDK's default */
    private fun source(serverOnly: Boolean) = if (serverOnly) Source.SERVER else Source.DEFAULT

    /** Reports this write's success or failure to [callback] */
    private fun Task<Void>.then(callback: FirestoreWriteCallback) {
        addOnSuccessListener { callback.onDone() }
        addOnFailureListener { error -> callback.onError(error.toBridgeError()) }
    }

    /** Runs [block], reporting what it throws (the SDK refusing a query's shape, say) to [onError] as the request's failure */
    private inline fun guarded(onError: (FirebaseBridgeError) -> Unit, block: () -> Unit) {
        try {
            block()
        } catch (ex: Exception) {
            onError(ex.toBridgeError())
        }
    }

    /** Registers a listener with [register]; if that throws, reports it to [onError] and returns a listener that does nothing */
    private inline fun listening(onError: (FirebaseBridgeError) -> Unit, register: () -> com.google.firebase.firestore.ListenerRegistration): FirestoreListener =
        try {
            val registration = register()
            object : FirestoreListener {
                override fun remove() = registration.remove()
            }
        } catch (ex: Exception) {
            onError(ex.toBridgeError())
            object : FirestoreListener {
                override fun remove() = Unit
            }
        }

    private companion object {
        /** This document as the bridge passes it, or null if it doesn't exist */
        fun DocumentSnapshot.toDocument(): FirestoreDocument? =
            if (exists()) FirestoreDocument(id, data.orEmpty().toPlain()) else null

        /** These query results as the bridge passes them */
        fun QuerySnapshot.toSnapshot() = FirestoreQuerySnapshot(
            documents = documents.map { document -> FirestoreDocument(document.id, document.data.orEmpty().toPlain()) },
            isFromCache = metadata.isFromCache,
        )

        /** This query as the SDK runs it on [db] */
        fun FirestoreQuery.toFirestore(db: FirebaseFirestore): Query {
            var result: Query = if (isCollectionGroup) db.collectionGroup(collectionPath) else db.collection(collectionPath)
            filter?.let { result = result.where(it.toFirestore()) }
            if (limit > 0) result = result.limit(limit.toLong())
            return result
        }

        /** This filter as the SDK's [Filter] */
        fun FirestoreFilter.toFirestore(): Filter = when (this) {
            is FirestoreFilter.EqualTo -> Filter.equalTo(field, value)
            is FirestoreFilter.InArray -> Filter.inArray(field, values)
            is FirestoreFilter.ArrayContains -> Filter.arrayContains(field, value)
            is FirestoreFilter.GreaterThan -> Filter.greaterThan(field, value.toFirestoreValue())
            is FirestoreFilter.And -> Filter.and(*filters.map { it.toFirestore() }.toTypedArray())
            is FirestoreFilter.Or -> Filter.or(*filters.map { it.toFirestore() }.toTypedArray())
        }
    }
}

/**
 * [FunctionsBridge] over the Firebase Android SDK's callable functions
 */
class FirebaseFunctionsBridge : FunctionsBridge {
    override fun call(name: String, data: Map<String, Any?>?, callback: FunctionsCallback) {
        // the SDK sets up TLS the first time it's used, which is too slow for the main thread
        Dispatchers.IO.asExecutor().execute {
            try {
                Firebase.functions.getHttpsCallable(name).call(data?.toFirestoreFields())
                    .addOnSuccessListener { result -> callback.onResult(result.getData()) }
                    .addOnFailureListener { error -> callback.onError(error.toBridgeError()) }
            } catch (ex: Exception) {
                callback.onError(ex.toBridgeError())
            }
        }
    }
}

/**
 * A value the bridge passes as one Firestore takes it: the server-computed values become
 * [FieldValue]s and [Timestamp]s, and lists and maps are converted inside
 */
private fun Any?.toFirestoreValue(): Any? = when (this) {
    is FirestoreFieldValue.ServerTimestamp -> FieldValue.serverTimestamp()
    is FirestoreFieldValue.Delete -> FieldValue.delete()
    is FirestoreFieldValue.ArrayUnion -> FieldValue.arrayUnion(*values.map { it.toFirestoreValue() }.toTypedArray())
    is FirestoreFieldValue.ArrayRemove -> FieldValue.arrayRemove(*values.map { it.toFirestoreValue() }.toTypedArray())
    is FirestoreFieldValue.Timestamp -> Timestamp(Date(epochMillis))
    is List<*> -> map { it.toFirestoreValue() }
    is Map<*, *> -> entries.associate { (key, value) -> key as String to value.toFirestoreValue() }
    else -> this
}

/** These fields with their values as Firestore takes them ([toFirestoreValue]) */
private fun Map<String, Any?>.toFirestoreFields(): Map<String, Any?> = mapValues { (_, value) -> value.toFirestoreValue() }

/**
 * This error for the bridge, coded with the SDKs' names, or `UNAVAILABLE` when offline: Functions reports a call
 * that couldn't reach the server as `INTERNAL` or `DEADLINE_EXCEEDED`, with the network error only as a cause.
 */
internal fun Exception.toBridgeError(): FirebaseBridgeError = FirebaseBridgeError(
    code = if (generateSequence<Throwable>(this) { it.cause }.take(MAX_CAUSES).any(NetworkErrors::isOffline)) "UNAVAILABLE" else when (this) {
        is FirebaseFirestoreException -> code.name
        is FirebaseFunctionsException -> code.name
        is IllegalArgumentException -> "INVALID_ARGUMENT"
        else -> "UNKNOWN"
    },
    message = message ?: javaClass.simpleName,
)

/** How deep into an error's causes [toBridgeError] looks for a network error */
private const val MAX_CAUSES = 10
