package com.gbros.tabslite.data.tab.editor

/**
 * Remove characters that would break the chord markup from a chord name.
 */
fun sanitizeChordName(name: String): String = name.filterNot { it == '{' || it == '}' || it == '\n' || it == '\r' }.trim()

/**
 * Where [oldText] was edited to make [newText]: the lengths of the longest start and (not overlapping it) end the
 * two have in common
 */
internal fun commonAffix(oldText: String, newText: String): Pair<Int, Int> {
    val maxCommon = minOf(oldText.length, newText.length)
    var prefix = 0
    while (prefix < maxCommon && oldText[prefix] == newText[prefix]) prefix++
    var suffix = 0
    while (suffix < maxCommon - prefix && oldText[oldText.length - 1 - suffix] == newText[newText.length - 1 - suffix]) suffix++
    return prefix to suffix
}

/**
 * Move the chords of a line whose text changed from [oldText] to [newText], keeping each above the same character
 * where possible.
 *
 * The edit is located by [commonAffix]. Chords before the edit stay put,
 * chords after it shift by the change in length, and chords inside a replaced range move to its start. Chords at or
 * past the end of the line stay put when the edit is at the end of the line, so typing after a chord placed at the
 * end of the text puts the new characters under it.
 */
internal fun shiftChords(oldText: String, newText: String, chords: List<PlacedChord>): List<PlacedChord> {
    if (oldText == newText) return chords
    val (prefix, suffix) = commonAffix(oldText, newText)

    val oldRegionEnd = oldText.length - suffix
    val delta = newText.length - oldText.length
    return chords.map { chord ->
        val newOffset = when {
            chord.offset < prefix -> chord.offset
            suffix == 0 && chord.offset >= oldText.length -> chord.offset
            chord.offset >= oldRegionEnd -> chord.offset + delta
            else -> prefix
        }
        chord.copy(offset = newOffset.coerceAtLeast(0))
    }
}

