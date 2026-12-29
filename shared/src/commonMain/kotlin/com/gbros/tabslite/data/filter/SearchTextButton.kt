package com.gbros.tabslite.data.filter

/** A button that types a part of the search syntax ([SearchText]) for the user */
enum class SearchTextButton(
    /** What metrics call it */
    val metricName: String,
) {
    Song("song"),
    Artist("artist"),
    Lyrics("lyrics"),
    /** Quotes, which the cursor goes between */
    Phrase("phrase"),
    LeaveOut("leave_out"),
    ;

    /** The text a tap leaves in the field, with the cursor at [cursor] */
    data class Typed(val text: String, val cursor: Int)

    /**
     * What a tap leaves of [text], with [selectionStart] to [selectionEnd] selected (equal for a cursor). It goes before the
     * selected words, or at the cursor, with a space between it and other words.
     */
    fun type(text: String, selectionStart: Int, selectionEnd: Int): Typed {
        var start = minOf(selectionStart, selectionEnd).coerceIn(0, text.length)
        val end = maxOf(selectionStart, selectionEnd).coerceIn(start, text.length)
        val selected = text.substring(start, end).trim().replace("\"", "")
        start = if (selected.isEmpty()) end else start
        val before = text.substring(0, start).let { if (it.isEmpty() || it.last().isWhitespace() || it.last() == ':' || it.last() == '-') it else "$it " }
        val after = text.substring(end).trimStart()
        val prefix = when (this) {
            Song -> "${SearchScope.Song.key}:"
            Artist -> "${SearchScope.Artist.key}:"
            Lyrics -> "${SearchScope.Lyrics.key}:"
            LeaveOut -> "-"
            Phrase -> ""
        }
        val quoted = this == Phrase || selected.any { it.isWhitespace() }
        val typed = prefix + if (quoted) "\"$selected\"" else selected
        // inside empty quotes, and otherwise after what was typed
        val cursor = before.length + typed.length - if (quoted && selected.isEmpty()) 1 else 0
        return Typed(before + typed + if (after.isEmpty()) "" else " $after", cursor)
    }
}
