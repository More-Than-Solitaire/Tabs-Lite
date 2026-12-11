package com.gbros.tabslite.platform

import com.gbros.tabslite.utilities.AccessDeniedException
import com.gbros.tabslite.utilities.TabsBackend
import com.google.firebase.Timestamp
import com.google.firebase.firestore.FirebaseFirestoreException

/**
 * This document's fields as plain values for code outside `platform/`: Firestore timestamps become
 * epoch milliseconds, in nested maps and lists too. Everything else Firestore returns (strings,
 * booleans, Longs, Doubles, lists, maps) is already plain.
 */
internal fun Map<String, Any?>.toPlain(): Map<String, Any?> = mapValues { (_, value) -> plainValue(value) }

private fun plainValue(value: Any?): Any? = when (value) {
    is Timestamp -> value.toDate().time
    is Map<*, *> -> value.entries.associate { (key, item) -> key to plainValue(item) }
    is List<*> -> value.map(::plainValue)
    else -> value
}

/**
 * Run a Firestore request, turning its failures into the app's: [AccessDeniedException] when the
 * rules refuse it, and [TabsBackend.NoInternetException] when the server can't be reached
 */
internal suspend fun <T> firestoreCall(request: suspend () -> T): T = try {
    request()
} catch (ex: FirebaseFirestoreException) {
    throw when (ex.code) {
        FirebaseFirestoreException.Code.PERMISSION_DENIED,
        FirebaseFirestoreException.Code.NOT_FOUND,
        -> AccessDeniedException("Firestore refused the request (${ex.code})", ex)
        FirebaseFirestoreException.Code.UNAVAILABLE -> TabsBackend.NoInternetException("Firestore couldn't be reached", ex)
        else -> ex
    }
}
