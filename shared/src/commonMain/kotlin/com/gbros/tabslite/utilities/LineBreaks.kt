package com.gbros.tabslite.utilities

/**
 * This text with every character that Unicode ends a paragraph at as a `\n`, or a space for the information separators
 * (U+001C to U+001E). The length stays the same, and so does the `\r` of a `\r\n`.
 *
 * Text that wraps or can be edited needs this: with right-to-left text in the same paragraph, Compose crashes on any of the
 * others when it's asked where a character is (https://issuetracker.google.com/issues/600429826).
 */
fun String.withPlainLineBreaks(): String {
    if (none { it.endsParagraph() }) return this
    return buildString(length) {
        for ((i, c) in this@withPlainLineBreaks.withIndex()) {
            append(
                when {
                    !c.endsParagraph() -> c
                    c == '\r' && this@withPlainLineBreaks.getOrNull(i + 1) == '\n' -> c
                    c in '\u001C'..'\u001E' -> ' '
                    else -> '\n'
                }
            )
        }
    }
}

/** Whether Unicode ends a paragraph at this character (bidirectional class B), other than `\n` */
private fun Char.endsParagraph(): Boolean = this == '\r' || this in '\u001C'..'\u001E' || this == '\u0085' || this == '\u2029'
