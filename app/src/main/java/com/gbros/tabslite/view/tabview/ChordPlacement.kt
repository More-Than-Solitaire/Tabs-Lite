package com.gbros.tabslite.view.tabview

/** Space in pixels kept between two chord names on the same line. */
internal const val CHORD_GAP_PX = 16

/**
 * A chord name to place above a line of text.
 *
 * @param line the text line the chord's letter is on
 * @param letterLeft the x position of the letter the chord belongs to
 * @param width the measured width of the chord name
 */
internal data class ChordSlot(val line: Int, val letterLeft: Int, val width: Int)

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
internal fun placeChords(slots: List<ChordSlot>, maxWidth: Int?, gap: Int = CHORD_GAP_PX): IntArray {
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
