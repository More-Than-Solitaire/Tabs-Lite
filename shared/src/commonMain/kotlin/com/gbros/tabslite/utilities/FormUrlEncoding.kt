package com.gbros.tabslite.utilities

/** Encodes [value] the way `java.net.URLEncoder.encode(value, "utf-8")` does. */
internal fun formUrlEncode(value: String): String = buildString {
    for (byte in value.encodeToByteArray()) {
        val c = (byte.toInt() and 0xff).toChar()
        when {
            c in 'a'..'z' || c in 'A'..'Z' || c in '0'..'9' || c == '.' || c == '-' || c == '*' || c == '_' -> append(c)
            c == ' ' -> append('+')
            else -> {
                append('%')
                append(HEX[(byte.toInt() shr 4) and 0xf])
                append(HEX[byte.toInt() and 0xf])
            }
        }
    }
}

/** The uppercase hex digits, by value */
private const val HEX = "0123456789ABCDEF"
