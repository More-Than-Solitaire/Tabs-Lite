package com.gbros.tabslite.platform

import com.google.firebase.Timestamp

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
