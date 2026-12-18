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
 * How much wider to make some spaces in a line of lyrics so that chords don't run into each other and words are
 * never split. A chord may reach over the words after it as long as they have no chord there, so the lyrics only
 * move where a chord would come within [gap] of the next one, and only by as much as it's missing. That room goes
 * in the last space before the next chord. Where there's no space between two chords (in the same word), the later
 * one moves right instead, as [placeChords] does, and if that takes it past the end of its word, the words after it
 * move along so it isn't drawn over a later one.
 *
 * @param text one line of lyrics
 * @param chordColumns the index in [text] of the letter each chord is on, in order
 * @param chordWidths the width of each chord's button
 * @param letterLeft the x position of the letter at an index of [text] as drawn without any extra room, in the
 * same units as [chordWidths]
 * @return the extra width for the space at each index that needs it
 */
fun roomForChords(
    text: String,
    chordColumns: List<Int>,
    chordWidths: List<Int>,
    letterLeft: (index: Int) -> Int,
    gap: Int = CHORD_GAP_PX,
): Map<Int, Int> {
    val room = mutableMapOf<Int, Int>()
    // where a letter is with the room added so far in the spaces before it
    fun left(index: Int) = letterLeft(index) + room.entries.sumOf { (space, extra) -> if (space < index) extra else 0 }

    var right = 0 // where the previous chord ends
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
 * A line of lyrics as drawn, where a chord over a space can wrap to the next line without the word before it.
 * A plain space would let the line break after it, leaving its chord at the end of the line (or past it); so the
 * space under each chord doesn't break, and a zero-width break goes just before it instead. The line still breaks
 * only where it has to, and a chord on the word itself, or right after it, still wraps with the word.
 *
 * @param text the text as drawn
 * @param breaksBefore the indices in the original text that a break was put before, in order
 */
class ChordSpaceBreaks private constructor(val text: String, val breaksBefore: List<Int>) {
    /** Where the character at [index] in the original text is in [text] */
    fun shown(index: Int): Int = index + breaksBefore.count { it <= index }

    /** The index in the original text of the character at [shownIndex] in [text] (a break counts as the character after it) */
    fun original(shownIndex: Int): Int = shownIndex - breaksBefore.withIndex().count { (k, index) -> index + k < shownIndex }

    companion object {
        /** A zero-width space: somewhere the line may break, which takes no room */
        const val BREAK = '\u200B'
        private const val NO_BREAK_SPACE = '\u00A0'

        /**
         * @param text one line of lyrics
         * @param chordColumns the index in [text] of the character each chord is over
         */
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
