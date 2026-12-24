package com.gbros.tabslite.data.firebase

import com.gbros.tabslite.utilities.AccessDeniedException
import com.gbros.tabslite.utilities.TabsBackend
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException

// Swift can't implement Kotlin `suspend` functions or `Flow`s, so everything here is a callback; the
// suspend functions below wrap them. Timestamps Firestore returns arrive as epoch milliseconds.

/** A query filter, as Firestore's `Filter` */
sealed class FirestoreFilter {
    /** The field equals [value] */
    data class EqualTo(val field: String, val value: Any) : FirestoreFilter()

    /** Firestore's `in` */
    data class InArray(val field: String, val values: List<Any>) : FirestoreFilter()

    /** The list in the field contains [value] (Firestore's `array-contains`) */
    data class ArrayContains(val field: String, val value: Any) : FirestoreFilter()

    /** [value] may be a [FirestoreFieldValue.Timestamp] */
    data class GreaterThan(val field: String, val value: Any) : FirestoreFilter()

    /** Every one of [filters] matches */
    data class And(val filters: List<FirestoreFilter>) : FirestoreFilter()

    /** At least one of [filters] matches */
    data class Or(val filters: List<FirestoreFilter>) : FirestoreFilter()
}

/**
 * A null [filter] matches every document; [limit] applies only if it's more than 0. If [isCollectionGroup],
 * [collectionPath] is only a collection's name, and the query finds documents in every collection with that name.
 */
data class FirestoreQuery(
    val collectionPath: String,
    val filter: FirestoreFilter?,
    val limit: Int = 0,
    val isCollectionGroup: Boolean = false,
)

/** A value written specially: one of Firestore's `FieldValue`s, or a [Timestamp] */
sealed class FirestoreFieldValue {
    /** The server's time (Firestore's `FieldValue.serverTimestamp()`) */
    data object ServerTimestamp : FirestoreFieldValue()

    /** Removes the field (Firestore's `FieldValue.delete()`) */
    data object Delete : FirestoreFieldValue()

    /** Firestore's `FieldValue.arrayUnion` of [values] */
    data class ArrayUnion(val values: List<Any>) : FirestoreFieldValue()

    /** Firestore's `FieldValue.arrayRemove` of [values] */
    data class ArrayRemove(val values: List<Any>) : FirestoreFieldValue()

    /** Read back as epoch milliseconds */
    data class Timestamp(val epochMillis: Long) : FirestoreFieldValue()
}

/** One write of a batch ([FirestoreBridge.commitBatch]) */
sealed class FirestoreWrite {
    /** Writes [fields] to the document at [path], replacing it, or merging them into it if [merge] */
    data class Set(val path: String, val fields: Map<String, Any?>, val merge: Boolean) : FirestoreWrite()

    /** Changes [fields] of the existing document at [path] */
    data class Update(val path: String, val fields: Map<String, Any?>) : FirestoreWrite()

    /** Deletes the document at [path] */
    data class Delete(val path: String) : FirestoreWrite()
}

/** [id] is the last part of the document's path */
data class FirestoreDocument(val id: String, val fields: Map<String, Any?>)

/** A query's documents; [isFromCache] if they came from the device's cache rather than the server */
data class FirestoreQuerySnapshot(val documents: List<FirestoreDocument>, val isFromCache: Boolean)

/** [code] is the error code's name as the Android SDKs name them, e.g. `UNAVAILABLE` (offline) or `PERMISSION_DENIED` */
data class FirebaseBridgeError(val code: String, val message: String)

/** [FirebaseBridgeError] as an exception; [code] is as in [FirebaseBridgeError.code] */
class FirebaseBridgeException(val code: String, message: String) : Exception(message) {
    /** Whether the server couldn't be reached */
    val isUnavailable: Boolean get() = code == UNAVAILABLE

    /** Refused by the rules, or as a query Firestore can't run, so sending it again would fail the same way */
    val isRefused: Boolean get() = code == PERMISSION_DENIED || code == INVALID_ARGUMENT || code == FAILED_PRECONDITION

    companion object {
        /** The [code] when the server couldn't be reached (offline) */
        const val UNAVAILABLE = "UNAVAILABLE"
        /** The [code] when the rules refuse a request */
        const val PERMISSION_DENIED = "PERMISSION_DENIED"
        /** The `NOT_FOUND` error [code] */
        const val NOT_FOUND = "NOT_FOUND"
        /** The `INVALID_ARGUMENT` error [code] */
        const val INVALID_ARGUMENT = "INVALID_ARGUMENT"
        /** The `FAILED_PRECONDITION` error [code] */
        const val FAILED_PRECONDITION = "FAILED_PRECONDITION"
    }
}

/** Receives one document read, or each change of a listened-to document */
interface FirestoreDocumentCallback {
    /** [document] is null if it doesn't exist */
    fun onDocument(document: FirestoreDocument?)

    /** Called if the read fails, or the listener stops with an error */
    fun onError(error: FirebaseBridgeError)
}

/** Receives one query's documents, or each change of a listened-to query */
interface FirestoreQueryCallback {
    /** Called with the query's documents */
    fun onSnapshot(snapshot: FirestoreQuerySnapshot)

    /** Called if the query fails, or the listener stops with an error */
    fun onError(error: FirebaseBridgeError)
}

/** Told when a write is done */
interface FirestoreWriteCallback {
    /** Called once the server accepts the write */
    fun onDone()

    /** Called if the write fails */
    fun onError(error: FirebaseBridgeError)
}

/** A listener from [FirestoreBridge.listenDocument] or [FirestoreBridge.listenQuery] */
interface FirestoreListener {
    /** Stops the listener */
    fun remove()
}

/** The work of a one-document transaction ([FirestoreBridge.runTransaction]) */
interface FirestoreTransactionUpdate {
    /** [current] is null if it doesn't exist. Called on a background thread, maybe more than once if the transaction is retried. */
    fun update(current: FirestoreDocument?): FirestoreTransactionWrite
}

/** A null [merge] writes nothing */
data class FirestoreTransactionWrite(val merge: Map<String, Any?>?, val result: String)

/** Told how a transaction ended */
interface FirestoreTransactionCallback {
    /** Called with [FirestoreTransactionWrite.result] once the transaction is committed */
    fun onResult(result: String)

    /** Called if the transaction fails */
    fun onError(error: FirebaseBridgeError)
}

/** Paths are slash-separated, like `tabs/123`. */
interface FirestoreBridge {
    /** A new random document ID in [collectionPath] */
    fun autoId(collectionPath: String): String

    /** Unless [serverOnly], Firestore falls back to its cache when offline */
    fun getDocument(path: String, serverOnly: Boolean, callback: FirestoreDocumentCallback)

    /** Reads the documents [query] finds; unless [serverOnly], Firestore falls back to its cache when offline */
    fun getQuery(query: FirestoreQuery, serverOnly: Boolean, callback: FirestoreQueryCallback)

    /** The write is applied to the local cache at once; [callback] is called once the server accepts or refuses it. */
    fun setDocument(path: String, fields: Map<String, Any?>, merge: Boolean, callback: FirestoreWriteCallback)

    /** Changes [fields] of the existing document at [path] */
    fun updateDocument(path: String, fields: Map<String, Any?>, callback: FirestoreWriteCallback)

    /** Deletes the document at [path] */
    fun deleteDocument(path: String, callback: FirestoreWriteCallback)

    /** All of them or none */
    fun commitBatch(writes: List<FirestoreWrite>, callback: FirestoreWriteCallback)

    /** Calls [callback] with the document now and whenever it changes, until the listener is removed */
    fun listenDocument(path: String, callback: FirestoreDocumentCallback): FirestoreListener

    /** [includeMetadataChanges] also calls it when only [FirestoreQuerySnapshot.isFromCache] changes */
    fun listenQuery(query: FirestoreQuery, includeMetadataChanges: Boolean, callback: FirestoreQueryCallback): FirestoreListener

    /** Reads the document at [path] and maybe merges fields into it, in one transaction */
    fun runTransaction(path: String, update: FirestoreTransactionUpdate, callback: FirestoreTransactionCallback)
}

/** Receives the result of a Cloud Functions call */
interface FunctionsCallback {
    /** Called with what the function returned */
    fun onResult(data: Any?)

    /** Called if the call fails */
    fun onError(error: FirebaseBridgeError)
}

/** Cloud Functions callables, through the platform's SDK */
interface FunctionsBridge {
    /** Calls the callable function [name] with [data] */
    fun call(name: String, data: Map<String, Any?>?, callback: FunctionsCallback)
}

/** The document at [path], or null if it doesn't exist; throws [FirebaseBridgeException] on failure */
internal suspend fun FirestoreBridge.get(path: String, serverOnly: Boolean = false): FirestoreDocument? =
    suspendCancellableCoroutine { continuation ->
        getDocument(path, serverOnly, object : FirestoreDocumentCallback {
            override fun onDocument(document: FirestoreDocument?) = continuation.resume(document)

            override fun onError(error: FirebaseBridgeError) = continuation.resumeWithException(error.toException())
        })
    }

/** The documents [query] finds; throws [FirebaseBridgeException] on failure */
internal suspend fun FirestoreBridge.get(query: FirestoreQuery, serverOnly: Boolean = false): FirestoreQuerySnapshot =
    suspendCancellableCoroutine { continuation ->
        getQuery(query, serverOnly, object : FirestoreQueryCallback {
            override fun onSnapshot(snapshot: FirestoreQuerySnapshot) = continuation.resume(snapshot)

            override fun onError(error: FirebaseBridgeError) = continuation.resumeWithException(error.toException())
        })
    }

/** [FirestoreBridge.setDocument], returning once the server accepts it */
internal suspend fun FirestoreBridge.set(path: String, fields: Map<String, Any?>, merge: Boolean = false) =
    suspendCancellableCoroutine { continuation ->
        setDocument(path, fields, merge, continuation.writeCallback())
    }

/** [FirestoreBridge.updateDocument], returning once the server accepts it */
internal suspend fun FirestoreBridge.update(path: String, fields: Map<String, Any?>) =
    suspendCancellableCoroutine { continuation ->
        updateDocument(path, fields, continuation.writeCallback())
    }

/** [FirestoreBridge.deleteDocument], returning once the server accepts it */
internal suspend fun FirestoreBridge.delete(path: String) =
    suspendCancellableCoroutine { continuation ->
        deleteDocument(path, continuation.writeCallback())
    }

/** [FirestoreBridge.commitBatch] of [writes], returning once the server accepts it */
internal suspend fun FirestoreBridge.batch(vararg writes: FirestoreWrite) =
    suspendCancellableCoroutine { continuation ->
        commitBatch(writes.toList(), continuation.writeCallback())
    }

/** [FirestoreBridge.runTransaction], returning the [FirestoreTransactionWrite.result] that [update] gave */
internal suspend fun FirestoreBridge.transaction(path: String, update: (FirestoreDocument?) -> FirestoreTransactionWrite): String =
    suspendCancellableCoroutine { continuation ->
        runTransaction(
            path,
            object : FirestoreTransactionUpdate {
                override fun update(current: FirestoreDocument?) = update(current)
            },
            object : FirestoreTransactionCallback {
                override fun onResult(result: String) = continuation.resume(result)

                override fun onError(error: FirebaseBridgeError) = continuation.resumeWithException(error.toException())
            },
        )
    }

/** What the callable function [name] returned; throws [FirebaseBridgeException] on failure */
internal suspend fun FunctionsBridge.call(name: String, data: Map<String, Any?>?): Any? =
    suspendCancellableCoroutine { continuation ->
        call(name, data, object : FunctionsCallback {
            override fun onResult(data: Any?) = continuation.resume(data)

            override fun onError(error: FirebaseBridgeError) = continuation.resumeWithException(error.toException())
        })
    }

/** A write callback that resumes this continuation */
private fun kotlinx.coroutines.CancellableContinuation<Unit>.writeCallback() = object : FirestoreWriteCallback {
    override fun onDone() = resume(Unit)

    override fun onError(error: FirebaseBridgeError) = resumeWithException(error.toException())
}

/** This error as a [FirebaseBridgeException] */
private fun FirebaseBridgeError.toException() = FirebaseBridgeException(code, message)

/** For a request whose failures the caller tells apart: refused by the rules, or the server out of reach */
internal suspend fun <T> firestoreCall(request: suspend () -> T): T = try {
    request()
} catch (ex: FirebaseBridgeException) {
    throw when (ex.code) {
        FirebaseBridgeException.PERMISSION_DENIED, FirebaseBridgeException.NOT_FOUND -> AccessDeniedException("Firestore refused the request (${ex.code})", ex)
        FirebaseBridgeException.UNAVAILABLE -> TabsBackend.NoInternetException("Firestore couldn't be reached", ex)
        else -> ex
    }
}
