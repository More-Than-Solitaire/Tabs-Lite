package com.gbros.tabslite.data

import kotlinx.serialization.json.Json

/**
 * Lists of strings stored as JSON the way Gson wrote them, so rows written by older versions (with
 * Gson) and by this one are the same text.
 */
internal object GsonCompatibleJson {
    /** Parses for [decodeStrings] */
    private val json = Json { isLenient = true }

    /** [values] as a JSON array escaped the way Gson escapes it; the text `null` for null */
    fun encodeStrings(values: List<String>?): String {
        if (values == null) return "null"
        return buildString {
            append('[')
            values.forEachIndexed { index, value ->
                if (index > 0) append(',')
                appendQuoted(value)
            }
            append(']')
        }
    }

    /** Empty for `null` */
    fun decodeStrings(text: String): List<String> = json.decodeFromString<List<String>?>(text).orEmpty()

    /** Appends [value] as a JSON string, escaping the characters Gson escapes */
    private fun StringBuilder.appendQuoted(value: String) {
        append('"')
        for (c in value) {
            when (c) {
                '"' -> append("\\\"")
                '\\' -> append("\\\\")
                '\t' -> append("\\t")
                '\b' -> append("\\b")
                '\n' -> append("\\n")
                '\r' -> append("\\r")
                '\u000c' -> append("\\f")
                '<', '>', '&', '=', '\'', '\u2028', '\u2029' -> appendUnicodeEscape(c)
                else -> if (c < ' ') appendUnicodeEscape(c) else append(c)
            }
        }
        append('"')
    }

    /** Appends [c] as a lowercase `\uXXXX` escape */
    private fun StringBuilder.appendUnicodeEscape(c: Char) {
        append("\\u").append(c.code.toString(16).padStart(4, '0'))
    }
}
