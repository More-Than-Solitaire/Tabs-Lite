package com.gbros.tabslite.data.firebase

import com.gbros.tabslite.utilities.AccessDeniedException
import com.gbros.tabslite.utilities.TabsBackend
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException

// Firestore and Cloud Functions as plain callbacks, for platforms that reach Firebase through an SDK
// written in another language, or to keep the queries in one place. The Android app implements these over
// the Firebase Android SDK (app/src/full/java/com/gbros/tabslite/platform/FirebaseBridges.kt) and the iOS app in Swift over the Firebase iOS SDK
// (ios/TabsLite/Platform/FirebaseBridges.swift), and the Kotlin code that uses them
// (BridgedTabsBackend, ...) runs the same queries on both. Swift can't implement Kotlin `suspend` functions or `Flow`s,
// so everything here is a
// callback; the suspend functions below wrap them.
//
// Values are plain: strings, booleans, Longs (integers), Doubles, lists and maps, and null. Times
// Firestore returns (timestamps) arrive as epoch milliseconds, as the Android app's
// `FirestoreValues.toPlain` gives them. Values written may also be a [FirestoreFieldValue].

/**
 * A query filter, as Firestore's `Filter`
 */
sealed class FirestoreFilter {
    data class EqualTo(val field: String, val value: Any) : FirestoreFilter()

    /** The field is one of [values] (Firestore's `in`) */
    data class InArray(val field: String, val values: List<Any>) : FirestoreFilter()

    data class ArrayContains(val field: String, val value: Any) : FirestoreFilter()

    /** The field is more than [value], which may be a [FirestoreFieldValue.Timestamp] */
    data class GreaterThan(val field: String, val value: Any) : FirestoreFilter()

    data class And(val filters: List<FirestoreFilter>) : FirestoreFilter()

    data class Or(val filters: List<FirestoreFilter>) : FirestoreFilter()
}

/**
 * The documents of [collectionPath] that match [filter] (all of them if null), at most [limit] of
 * them if it's more than 0
 */
data class FirestoreQuery(val collectionPath: String, val filter: FirestoreFilter?, val limit: Int = 0)

/**
 * A value that's worked out by the server when it's written, as Firestore's `FieldValue`
 */
sealed class FirestoreFieldValue {
    /** The server's time */
    data object ServerTimestamp : FirestoreFieldValue()

    /** Removes the field */
    data object Delete : FirestoreFieldValue()

    /** Adds [values] to the list in the field, if they aren't in it yet */
    data class ArrayUnion(val values: List<Any>) : FirestoreFieldValue()

    /** Removes [values] from the list in the field */
    data class ArrayRemove(val values: List<Any>) : FirestoreFieldValue()

    /** A Firestore timestamp at [epochMillis] (read back as epoch milliseconds) */
    data class Timestamp(val epochMillis: Long) : FirestoreFieldValue()
}

/**
 * One write of a batch ([FirestoreBridge.commitBatch]), applied together with the others or not at all
 */
sealed class FirestoreWrite {
    data class Set(val path: String, val fields: Map<String, Any?>, val merge: Boolean) : FirestoreWrite()

    data class Update(val path: String, val fields: Map<String, Any?>) : FirestoreWrite()

    data class Delete(val path: String) : FirestoreWrite()
}

/**
 * One document
 *
 * @property id The document ID (the last part of its path)
 */
data class FirestoreDocument(val id: String, val fields: Map<String, Any?>)

/**
 * A query's documents
 *
 * @property isFromCache Whether they came from the device's cache rather than the server
 */
data class FirestoreQuerySnapshot(val documents: List<FirestoreDocument>, val isFromCache: Boolean)

/**
 * A failure reported by Firestore or Functions
 *
 * @property code The error code's name, as the Android SDKs name them: `UNAVAILABLE` (offline),
 * `PERMISSION_DENIED`, `NOT_FOUND`, `ALREADY_EXISTS`, ...
 */
data class FirebaseBridgeError(val code: String, val message: String)

/**
 * [FirebaseBridgeError] as an exception
 */
class FirebaseBridgeException(val code: String, message: String) : Exception(message) {
    val isUnavailable: Boolean get() = code == UNAVAILABLE

    /**
     * Whether the request itself was refused (by the rules, or as a query Firestore can't run), so
     * sending it again would fail the same way, unlike a timeout or a server error
     */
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
    /**
     * @param document The document, or null if it doesn't exist
     */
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

/**
 * Stops a listener from [FirestoreBridge.listenDocument] or [FirestoreBridge.listenQuery]
 */
interface FirestoreListener {
    fun remove()
}

/**
 * The work of a one-document transaction ([FirestoreBridge.runTransaction])
 */
interface FirestoreTransactionUpdate {
    /**
     * Decide what to write, given the document as the transaction read it (null if it doesn't
     * exist). Called on a background thread, maybe more than once if the transaction is retried.
     */
    fun update(current: FirestoreDocument?): FirestoreTransactionWrite
}

/**
 * @property merge Fields to merge into the document, or null to write nothing
 * @property result What the transaction returns
 */
data class FirestoreTransactionWrite(val merge: Map<String, Any?>?, val result: String)

interface FirestoreTransactionCallback {
    fun onResult(result: String)

    fun onError(error: FirebaseBridgeError)
}

/**
 * Firestore, through the platform's SDK. Paths are slash-separated, like `tabs/123`.
 */
interface FirestoreBridge {
    /**
     * A new random document ID in [collectionPath]
     */
    fun autoId(collectionPath: String): String

    /**
     * @param serverOnly ask the server only (Firestore's `Source.SERVER`); otherwise Firestore falls
     * back to its cache when offline
     */
    fun getDocument(path: String, serverOnly: Boolean, callback: FirestoreDocumentCallback)

    fun getQuery(query: FirestoreQuery, serverOnly: Boolean, callback: FirestoreQueryCallback)

    /**
     * Write [fields] to the document, replacing it, or merging them into it if [merge]. The write is
     * applied to the local cache at once; [callback] is called once the server accepts or refuses it.
     */
    fun setDocument(path: String, fields: Map<String, Any?>, merge: Boolean, callback: FirestoreWriteCallback)

    /**
     * Change [fields] of the existing document
     */
    fun updateDocument(path: String, fields: Map<String, Any?>, callback: FirestoreWriteCallback)

    fun deleteDocument(path: String, callback: FirestoreWriteCallback)

    /**
     * Apply [writes] in one batch: all of them or none
     */
    fun commitBatch(writes: List<FirestoreWrite>, callback: FirestoreWriteCallback)

    /**
     * Call [callback] with the document now and whenever it changes, until the listener is removed
     */
    fun listenDocument(path: String, callback: FirestoreDocumentCallback): FirestoreListener

    /**
     * Call [callback] with the query's documents now and whenever they change, until the listener
     * is removed
     *
     * @param includeMetadataChanges also call it when only [FirestoreQuerySnapshot.isFromCache]
     * changes
     */
    fun listenQuery(query: FirestoreQuery, includeMetadataChanges: Boolean, callback: FirestoreQueryCallback): FirestoreListener

    /**
     * Read the document at [path] and maybe merge fields into it, in one transaction
     */
    fun runTransaction(path: String, update: FirestoreTransactionUpdate, callback: FirestoreTransactionCallback)
}

interface FunctionsCallback {
    /**
     * @param data What the function returned: plain values, as for Firestore
     */
    fun onResult(data: Any?)

    fun onError(error: FirebaseBridgeError)
}

/**
 * Cloud Functions callables, through the platform's SDK
 */
interface FunctionsBridge {
    fun call(name: String, data: Map<String, Any?>?, callback: FunctionsCallback)
}

//#region suspend wrappers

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

/**
 * Run a request whose failures the caller tells apart: turns the rules refusing it into
 * [AccessDeniedException], and the server being out of reach into [TabsBackend.NoInternetException],
 * (what Android's Firebase SDK exceptions are named after)
 */
internal suspend fun <T> firestoreCall(request: suspend () -> T): T = try {
    request()
} catch (ex: FirebaseBridgeException) {
    throw when (ex.code) {
        FirebaseBridgeException.PERMISSION_DENIED, FirebaseBridgeException.NOT_FOUND -> AccessDeniedException("Firestore refused the request (${ex.code})", ex)
        FirebaseBridgeException.UNAVAILABLE -> TabsBackend.NoInternetException("Firestore couldn't be reached", ex)
        else -> ex
    }
}

//#endregion
