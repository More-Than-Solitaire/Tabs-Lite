package com.gbros.tabslite.ui.tab

/** Space in pixels kept between two chord names on the same line. */
internal const val CHORD_GAP_PX = 16

/**
 * A chord name to place above a line of text.
 *
 * @param line the text line the chord's letter is on
 * @param letterLeft the x position of the letter the chord belongs to
 * @param width the measured width of the chord name
 */
data class ChordSlot(val line: Int, val letterLeft: Int, val width: Int)

/**
 * How much wider to make some spaces in a line of lyrics so that each word has room for its chords and words
 * are never split. A word with chords needs room for them drawn in order, each over its letter unless the chord
 * before it is in the way (when it moves right, as [placeChords] does), plus a [gap] before the next word's
 * chords. Where that's wider than the word, the space after the word gets the difference, so the room goes
 * between words. A run of spaces with a chord on it counts as a word too, from that chord on, and gets the
 * room on its own last space.
 *
 * @param text one line of lyrics
 * @param chordColumns the index in [text] of the letter each chord is on, in order
 * @param chordWidths the width of each chord's button
 * @param textWidth the width of `text.substring(start, end)` as drawn, in the same units as [chordWidths]
 * @return the extra width for the space at each index that needs it
 */
fun roomForChords(
    text: String,
    chordColumns: List<Int>,
    chordWidths: List<Int>,
    textWidth: (start: Int, end: Int) -> Int,
    gap: Int = CHORD_GAP_PX,
): Map<Int, Int> {
    fun isSpace(i: Int) = text[i] == ' '
    val chordAt = chordColumns.toSet()
    val starts = mutableListOf(0)
    for (i in 1 until text.length) {
        if (isSpace(i) != isSpace(i - 1) || (isSpace(i) && i in chordAt)) starts.add(i)
    }

    val room = mutableMapOf<Int, Int>()
    var next = 0 // index of the next chord
    for ((n, start) in starts.withIndex()) {
        val end = if (n + 1 < starts.size) starts[n + 1] else text.length
        if (start >= end) continue
        var right = Int.MIN_VALUE
        while (next < chordColumns.size && chordColumns[next] < end) {
            val letter = textWidth(start, chordColumns[next].coerceAtLeast(start))
            val x = if (right == Int.MIN_VALUE) letter else maxOf(letter, right + gap)
            right = x + chordWidths[next]
            next++
        }
        if (right == Int.MIN_VALUE) continue // no chords in this word

        val extra = right + gap - textWidth(start, end)
        // a word's room goes in the space after it; a run of spaces takes it in its own last space
        val space = if (isSpace(start)) end - 1 else end.takeIf { it < text.length && isSpace(it) }
        if (extra > 0 && space != null) room[space] = (room[space] ?: 0) + extra
    }
    return room
}

/**
 * Picks the x position of each chord (in text order) so that chords on the same line don't overlap
 * and, when [maxWidth] is given, don't extend past it.
 *
 * Each chord sits over its letter where it can. A chord too close to the previous one is pushed
 * right; if that would take a chord past [maxWidth], it is pulled back to the edge and the chords
 * before it on the line move left just as far as needed to keep the gaps. If a line's chords are
 * wider than [maxWidth] all together, the first ones are held at 0 and overlap rather than any going
 * off screen.
 *
 * @param maxWidth the width chords must stay within, or null for no limit (for blocks that scroll
 * horizontally)
 */
fun placeChords(slots: List<ChordSlot>, maxWidth: Int?, gap: Int = CHORD_GAP_PX): IntArray {
    val xs = IntArray(slots.size)
    var lineStart = 0
    while (lineStart < slots.size) {
        var lineEnd = lineStart
        while (lineEnd < slots.size && slots[lineEnd].line == slots[lineStart].line) lineEnd++

        // push chords right so they don't overlap the one before
        var previousRight = Int.MIN_VALUE
        for (i in lineStart until lineEnd) {
            xs[i] = if (previousRight == Int.MIN_VALUE) slots[i].letterLeft else maxOf(slots[i].letterLeft, previousRight + gap)
            previousRight = xs[i] + slots[i].width
        }

        if (maxWidth != null) {
            // pull chords back from the right edge, moving earlier ones left only as far as needed
            var limit: Int = maxWidth
            for (i in lineEnd - 1 downTo lineStart) {
                xs[i] = minOf(xs[i], limit - slots[i].width)
                limit = xs[i] - gap
            }
            for (i in lineStart until lineEnd) xs[i] = maxOf(xs[i], 0)
        }

        lineStart = lineEnd
    }
    return xs
}
