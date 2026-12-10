package com.gbros.tabslite.utilities

/**
 * [value] encoded for a URL query the way `java.net.URLEncoder.encode(value, "utf-8")` does it:
 * letters, digits and `.-*_` stay as they are, a space becomes `+`, and every other UTF-8 byte
 * becomes `%XX` in uppercase hex.
 */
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

private const val HEX = "0123456789ABCDEF"
