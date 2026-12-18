package com.gbros.tabslite.data.firebase

import com.gbros.tabslite.utilities.AccessDeniedException
import com.gbros.tabslite.utilities.TabsBackend
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException

// Swift can't implement Kotlin `suspend` functions or `Flow`s, so everything here is a callback; the
// suspend functions below wrap them. Timestamps Firestore returns arrive as epoch milliseconds.

sealed class FirestoreFilter {
    data class EqualTo(val field: String, val value: Any) : FirestoreFilter()

    /** Firestore's `in` */
    data class InArray(val field: String, val values: List<Any>) : FirestoreFilter()

    data class ArrayContains(val field: String, val value: Any) : FirestoreFilter()

    /** [value] may be a [FirestoreFieldValue.Timestamp] */
    data class GreaterThan(val field: String, val value: Any) : FirestoreFilter()

    data class And(val filters: List<FirestoreFilter>) : FirestoreFilter()

    data class Or(val filters: List<FirestoreFilter>) : FirestoreFilter()
}

/** A null [filter] matches every document; [limit] applies only if it's more than 0 */
data class FirestoreQuery(val collectionPath: String, val filter: FirestoreFilter?, val limit: Int = 0)

sealed class FirestoreFieldValue {
    data object ServerTimestamp : FirestoreFieldValue()

    data object Delete : FirestoreFieldValue()

    data class ArrayUnion(val values: List<Any>) : FirestoreFieldValue()

    data class ArrayRemove(val values: List<Any>) : FirestoreFieldValue()

    /** Read back as epoch milliseconds */
    data class Timestamp(val epochMillis: Long) : FirestoreFieldValue()
}

sealed class FirestoreWrite {
    data class Set(val path: String, val fields: Map<String, Any?>, val merge: Boolean) : FirestoreWrite()

    data class Update(val path: String, val fields: Map<String, Any?>) : FirestoreWrite()

    data class Delete(val path: String) : FirestoreWrite()
}

/** [id] is the last part of the document's path */
data class FirestoreDocument(val id: String, val fields: Map<String, Any?>)

data class FirestoreQuerySnapshot(val documents: List<FirestoreDocument>, val isFromCache: Boolean)

/** [code] is the error code's name as the Android SDKs name them, e.g. `UNAVAILABLE` (offline) or `PERMISSION_DENIED` */
data class FirebaseBridgeError(val code: String, val message: String)

class FirebaseBridgeException(val code: String, message: String) : Exception(message) {
    val isUnavailable: Boolean get() = code == UNAVAILABLE

    /** Refused by the rules, or as a query Firestore can't run, so sending it again would fail the same way */
    val isRefused: Boolean get() = code == PERMISSION_DENIED || code == INVALID_ARGUMENT || code == FAILED_PRECONDITION

    companion object {
        const val UNAVAILABLE = "UNAVAILABLE"
        const val PERMISSION_DENIED = "PERMISSION_DENIED"
        const val NOT_FOUND = "NOT_FOUND"
        const val INVALID_ARGUMENT = "INVALID_ARGUMENT"
        const val FAILED_PRECONDITION = "FAILED_PRECONDITION"
    }
}

interface FirestoreDocumentCallback {
    /** [document] is null if it doesn't exist */
    fun onDocument(document: FirestoreDocument?)

    fun onError(error: FirebaseBridgeError)
}

interface FirestoreQueryCallback {
    fun onSnapshot(snapshot: FirestoreQuerySnapshot)

    fun onError(error: FirebaseBridgeError)
}

interface FirestoreWriteCallback {
    fun onDone()

    fun onError(error: FirebaseBridgeError)
}

interface FirestoreListener {
    fun remove()
}

interface FirestoreTransactionUpdate {
    /** [current] is null if it doesn't exist. Called on a background thread, maybe more than once if the transaction is retried. */
    fun update(current: FirestoreDocument?): FirestoreTransactionWrite
}

/** A null [merge] writes nothing */
data class FirestoreTransactionWrite(val merge: Map<String, Any?>?, val result: String)

interface FirestoreTransactionCallback {
    fun onResult(result: String)

    fun onError(error: FirebaseBridgeError)
}

/** Paths are slash-separated, like `tabs/123`. */
interface FirestoreBridge {
    fun autoId(collectionPath: String): String

    /** Unless [serverOnly], Firestore falls back to its cache when offline */
    fun getDocument(path: String, serverOnly: Boolean, callback: FirestoreDocumentCallback)

    fun getQuery(query: FirestoreQuery, serverOnly: Boolean, callback: FirestoreQueryCallback)

    /** The write is applied to the local cache at once; [callback] is called once the server accepts or refuses it. */
    fun setDocument(path: String, fields: Map<String, Any?>, merge: Boolean, callback: FirestoreWriteCallback)

    fun updateDocument(path: String, fields: Map<String, Any?>, callback: FirestoreWriteCallback)

    fun deleteDocument(path: String, callback: FirestoreWriteCallback)

    /** All of them or none */
    fun commitBatch(writes: List<FirestoreWrite>, callback: FirestoreWriteCallback)

    fun listenDocument(path: String, callback: FirestoreDocumentCallback): FirestoreListener

    /** [includeMetadataChanges] also calls it when only [FirestoreQuerySnapshot.isFromCache] changes */
    fun listenQuery(query: FirestoreQuery, includeMetadataChanges: Boolean, callback: FirestoreQueryCallback): FirestoreListener

    fun runTransaction(path: String, update: FirestoreTransactionUpdate, callback: FirestoreTransactionCallback)
}

interface FunctionsCallback {
    fun onResult(data: Any?)

    fun onError(error: FirebaseBridgeError)
}

interface FunctionsBridge {
    fun call(name: String, data: Map<String, Any?>?, callback: FunctionsCallback)
}

internal suspend fun FirestoreBridge.get(path: String, serverOnly: Boolean = false): FirestoreDocument? =
    suspendCancellableCoroutine { continuation ->
        getDocument(path, serverOnly, object : FirestoreDocumentCallback {
            override fun onDocument(document: FirestoreDocument?) = continuation.resume(document)

            override fun onError(error: FirebaseBridgeError) = continuation.resumeWithException(error.toException())
        })
    }

internal suspend fun FirestoreBridge.get(query: FirestoreQuery, serverOnly: Boolean = false): FirestoreQuerySnapshot =
    suspendCancellableCoroutine { continuation ->
        getQuery(query, serverOnly, object : FirestoreQueryCallback {
            override fun onSnapshot(snapshot: FirestoreQuerySnapshot) = continuation.resume(snapshot)

            override fun onError(error: FirebaseBridgeError) = continuation.resumeWithException(error.toException())
        })
    }

internal suspend fun FirestoreBridge.set(path: String, fields: Map<String, Any?>, merge: Boolean = false) =
    suspendCancellableCoroutine { continuation ->
        setDocument(path, fields, merge, continuation.writeCallback())
    }

internal suspend fun FirestoreBridge.update(path: String, fields: Map<String, Any?>) =
    suspendCancellableCoroutine { continuation ->
        updateDocument(path, fields, continuation.writeCallback())
    }

internal suspend fun FirestoreBridge.delete(path: String) =
    suspendCancellableCoroutine { continuation ->
        deleteDocument(path, continuation.writeCallback())
    }

internal suspend fun FirestoreBridge.batch(vararg writes: FirestoreWrite) =
    suspendCancellableCoroutine { continuation ->
        commitBatch(writes.toList(), continuation.writeCallback())
    }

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

internal suspend fun FunctionsBridge.call(name: String, data: Map<String, Any?>?): Any? =
    suspendCancellableCoroutine { continuation ->
        call(name, data, object : FunctionsCallback {
            override fun onResult(data: Any?) = continuation.resume(data)

            override fun onError(error: FirebaseBridgeError) = continuation.resumeWithException(error.toException())
        })
    }

private fun kotlinx.coroutines.CancellableContinuation<Unit>.writeCallback() = object : FirestoreWriteCallback {
    override fun onDone() = resume(Unit)

    override fun onError(error: FirebaseBridgeError) = resumeWithException(error.toException())
}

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
