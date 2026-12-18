package com.gbros.tabslite.ui.tab

/** Space in pixels kept between two chord names on the same line */
internal const val CHORD_GAP_PX = 16

/** A chord name to place above a line of text: the [line] and x position ([letterLeft]) of its letter, and its [width] */
data class ChordSlot(val line: Int, val letterLeft: Int, val width: Int)

/**
 * A chord may reach over the words after it as long as they have no chord there, so the lyrics only move where a
 * chord would come within [gap] of the next one. [letterLeft] is as drawn without any extra room.
 */
fun roomForChords(
    text: String,
    chordColumns: List<Int>,
    chordWidths: List<Int>,
    letterLeft: (index: Int) -> Int,
    gap: Int = CHORD_GAP_PX,
): Map<Int, Int> {
    val room = mutableMapOf<Int, Int>()
    fun left(index: Int) = letterLeft(index) + room.entries.sumOf { (space, extra) -> if (space < index) extra else 0 }

    var right = 0
    for ((i, column) in chordColumns.withIndex()) {
        var x = left(column)
        if (i > 0 && x < right + gap) {
            val spaceBefore = text.lastIndexOf(' ', startIndex = column - 1)
            if (spaceBefore >= chordColumns[i - 1]) {
                room[spaceBefore] = (room[spaceBefore] ?: 0) + right + gap - x
            } else {
                val spaceAfter = text.indexOf(' ', startIndex = column)
                if (spaceAfter >= 0 && left(spaceAfter) < right + gap) room[spaceAfter] = right + gap - left(spaceAfter)
            }
            x = right + gap
        }
        right = x + chordWidths[i]
    }
    return room
}

/**
 * If a line's chords are wider than [maxWidth] all together, the first ones are held at 0 and overlap rather than
 * any going off screen. [maxWidth] is null for blocks that scroll horizontally.
 */
fun placeChords(slots: List<ChordSlot>, maxWidth: Int?, gap: Int = CHORD_GAP_PX): IntArray {
    val xs = IntArray(slots.size)
    var lineStart = 0
    while (lineStart < slots.size) {
        var lineEnd = lineStart
        while (lineEnd < slots.size && slots[lineEnd].line == slots[lineStart].line) lineEnd++

        var previousRight = Int.MIN_VALUE
        for (i in lineStart until lineEnd) {
            xs[i] = if (previousRight == Int.MIN_VALUE) slots[i].letterLeft else maxOf(slots[i].letterLeft, previousRight + gap)
            previousRight = xs[i] + slots[i].width
        }

        if (maxWidth != null) {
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
