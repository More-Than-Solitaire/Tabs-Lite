package com.gbros.tabslite.data.tab.editor

/** Removes characters that would break the chord markup */
fun sanitizeChordName(name: String): String = name.filterNot { it == '{' || it == '}' || it == '\n' || it == '\r' }.trim()

/**
 * The lengths of the start and (not overlapping it) end the two have in common, the longest start first. Which of
 * several equal characters (spaces, line breaks) was typed or deleted only shows from [cursor], where it is in [newText].
 */
internal fun commonAffix(oldText: String, newText: String, cursor: Int? = null): Pair<Int, Int> {
    val maxCommon = minOf(oldText.length, newText.length)
    val afterCursor = cursor?.let { newText.length - it }?.takeIf { it in 0..maxCommon && oldText.endsWith(newText.substring(newText.length - it)) } ?: 0
    var prefix = 0
    while (prefix < maxCommon - afterCursor && oldText[prefix] == newText[prefix]) prefix++
    var suffix = afterCursor
    while (suffix < maxCommon - prefix && oldText[oldText.length - 1 - suffix] == newText[newText.length - 1 - suffix]) suffix++
    return prefix to suffix
}

/**
 * Chords at or past the end of the line stay put when the edit is at the end of the line, so typing after a chord
 * placed at the end of the text puts the new characters under it. The edit kept the first [prefix] and last [suffix]
 * characters.
 */
internal fun shiftChords(oldText: String, newText: String, chords: List<PlacedChord>, prefix: Int, suffix: Int): List<PlacedChord> {
    if (oldText == newText) return chords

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

