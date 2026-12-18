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
            val spaceBefore = text.lastIndexOfAny(SPACES, startIndex = column - 1)
            if (spaceBefore >= chordColumns[i - 1]) {
                room[spaceBefore] = (room[spaceBefore] ?: 0) + right + gap - x
            } else {
                val spaceAfter = text.indexOfAny(SPACES, startIndex = column)
                if (spaceAfter >= 0 && left(spaceAfter) < right + gap) room[spaceAfter] = right + gap - left(spaceAfter)
            }
            x = right + gap
        }
        right = x + chordWidths[i]
    }
    return room
}

/** The spaces room can go in: plain ones, and the ones that don't break under chords with no letter of their own */
private val SPACES = charArrayOf(' ', '\u00A0')

/**
 * A line of lyrics as drawn ([text]) with a zero-width break before each space under a chord ([breaksBefore], indices
 * in the original text), so a chord over a space can wrap to the next line without the word before it.
 */
class ChordSpaceBreaks private constructor(val text: String, val breaksBefore: List<Int>) {
    /** Where the character at [index] in the original text is in [text] */
    fun shown(index: Int): Int = index + breaksBefore.count { it <= index }

    /** The index in the original text of the character at [shownIndex] in [text] (a break counts as the character after it) */
    fun original(shownIndex: Int): Int = shownIndex - breaksBefore.withIndex().count { (k, index) -> index + k < shownIndex }

    companion object {
        /** A zero-width space: somewhere the line may break, which takes no room */
        const val BREAK = '\u200B'
        /** What a space under a chord becomes, so the line can't break after it */
        private const val NO_BREAK_SPACE = '\u00A0'

        /** Puts a break before each space in [text], one line of lyrics, that a chord is over ([chordColumns], indices into [text]) */
        fun of(text: String, chordColumns: List<Int>): ChordSpaceBreaks {
            val spaces = chordColumns.filter { text.getOrNull(it) == ' ' }.distinct().sorted()
            if (spaces.isEmpty()) return ChordSpaceBreaks(text, emptyList())
            val shown = StringBuilder(text.length + spaces.size)
            for ((index, char) in text.withIndex()) {
                if (index in spaces) shown.append(BREAK).append(NO_BREAK_SPACE) else shown.append(char)
            }
            return ChordSpaceBreaks(shown.toString(), spaces.toList())
        }
    }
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
