package com.gbros.tabslite.data

import kotlinx.serialization.json.Json

/**
 * Lists of strings stored as JSON the way Gson wrote them, so rows written by older versions (with
 * Gson) and by this one are the same text.
 *
 * Gson escapes more than JSON needs: HTML characters (`<`, `>`, `&`, `=`, `'`), control characters
 * and the line and paragraph separators U+2028 and U+2029, as lowercase `\uXXXX`, besides the
 * usual `\"`, `\\`, `\t`, `\b`, `\n`, `\r` and `\f`.
 */
internal object GsonCompatibleJson {
    private val json = Json { isLenient = true }

    /**
     * [values] as a JSON array, byte-for-byte what `Gson().toJson(values)` gives; `null` for null
     */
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

    /**
     * The strings in a JSON array written by [encodeStrings] or by Gson; empty for `null`
     */
    fun decodeStrings(text: String): List<String> = json.decodeFromString<List<String>?>(text).orEmpty()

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

    private fun StringBuilder.appendUnicodeEscape(c: Char) {
        append("\\u").append(c.code.toString(16).padStart(4, '0'))
    }
}
