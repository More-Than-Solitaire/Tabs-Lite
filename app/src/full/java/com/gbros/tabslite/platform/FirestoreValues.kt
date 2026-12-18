package com.gbros.tabslite.platform

import com.google.firebase.Timestamp

/**
 * This document's fields as plain values for code outside `platform/`: Firestore timestamps, in nested maps and
 * lists too, become epoch milliseconds
 */
internal fun Map<String, Any?>.toPlain(): Map<String, Any?> = mapValues { (_, value) -> plainValue(value) }

/** [value] with its Firestore timestamps as epoch milliseconds */
private fun plainValue(value: Any?): Any? = when (value) {
    is Timestamp -> value.toDate().time
    is Map<*, *> -> value.entries.associate { (key, item) -> key to plainValue(item) }
    is List<*> -> value.map(::plainValue)
    else -> value
}
