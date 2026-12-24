package com.gbros.tabslite.data.tab.editor

import com.gbros.tabslite.data.tab.TablatureTranspose
import com.gbros.tabslite.data.tab.TabTuning
import kotlin.math.abs

/** [line] is a line of a staff section (one string of a staff) and [column] a character in it */
data class StaffCursor(val line: Int, val column: Int)

/** Lines after an edit, and where the cursor is then */
data class StaffEdit(val lines: List<String>, val cursor: StaffCursor)

/**
 * Changes that affect a column apply to every string of the staff, so it stays aligned. Nothing assumes six
 * strings: a staff has as many lines as its tuning has strings.
 */
object TabStaff {
    /** What an empty cell holds */
    private const val FILLER = '-'
    /** A bar line */
    private const val BAR = '|'

    /** Hammer-on, pull-off, slides, bend, release, vibrato, muted */
    const val SYMBOLS = "hp/\\br~x"

    /** The lines of a new drum staff, lowest first like a tuning's strings: bass drum, snare, hi-hat, crash */
    val DRUM_LINES = listOf("B", "S", "HH", "C")

    /** A string's name at the start of its line: before a bar (`F# |`, or a drum's `HH|`), or a note before a space */
    private val STRING_NAME = Regex("^\\s*[A-Za-z][A-Za-z#]?\\s*(?=[|:])|^\\s*[A-Ga-g][#b]?(?=\\s)")

    /** The names on the lines of a whole staff, in each tuning and for drums, as [namesOf] gives them */
    private val WHOLE_STAVES: Set<List<String>> by lazy { (TabTuning.entries.map { it.strings } + listOf(DRUM_LINES)).map { namesOf(emptyStaff(stringNames(it))) }.toSet() }

    /** Whether [line] is a string of a staff, and so editable as a grid */
    fun isStringLine(line: String): Boolean = TablatureTranspose.isStaffLine(line)

    /**
     * Highest string first as tab is written, from the tuning's [strings] (lowest first). Names are padded to the same
     * width so the strings line up.
     */
    fun stringNames(strings: List<String>): List<String> {
        val names = strings.reversed().toMutableList()
        if (names.size > 1 && names.drop(1).any { it.equals(names[0], ignoreCase = true) }) names[0] = names[0].lowercase()
        val width = names.maxOfOrNull { it.length } ?: 0
        return names.map { it.padEnd(width) }
    }

    /** An empty staff for strings named [names] (see [stringNames]), [width] columns wide */
    fun emptyStaff(names: List<String>, width: Int = 24): List<String> = names.map { it + BAR + FILLER.toString().repeat(width) + BAR }

    /** Whether anything is written on the strings in [lines], besides dashes and bars */
    fun hasNotes(lines: List<String>): Boolean = lines.any { isStringLine(it) && bodyOf(it).any(Char::isLetterOrDigit) }

    /**
     * [lines] with their staves changed from the strings [from] to [to] (both lowest first). What's written stays on its
     * string, counted from the lowest one: strings are added or removed at the top. A staff that doesn't fit [from] stays.
     */
    fun renameStrings(lines: List<String>, from: List<String>, to: List<String>): List<String> {
        val renamed = mutableListOf<String>()
        var i = 0
        while (i < lines.size) {
            val staff = lines.slice(staffOf(lines, i))
            val isSeveral = from.isNotEmpty() && staff.size > from.size && staff.size % from.size == 0
            when {
                !isStringLine(staff.first()) -> renamed += staff
                // staves without an empty line between them
                isSeveral -> staff.chunked(from.size).forEach { renamed += renameStaff(it, from, to) }
                else -> renamed += renameStaff(staff, from, to)
            }
            i += staff.size
        }
        return renamed
    }

    /** [renameStrings] of one [staff] */
    private fun renameStaff(staff: List<String>, from: List<String>, to: List<String>): List<String> {
        val names = stringNames(to)
        val bodies = staff.map { line -> bodyOf(line).let { if (it.firstOrNull() in listOf(BAR, ':', ' ')) it else BAR + it } }
        if (staff.size == names.size) return names.zip(bodies) { name, body -> name + body }
        if (staff.size == from.size || namesOf(staff) in WHOLE_STAVES) {
            val added = List((names.size - staff.size).coerceAtLeast(0)) { bodies.first().map { if (it == BAR || it == ':' || it == ' ') it else FILLER }.joinToString("") }
            return names.zip(added + bodies.takeLast(names.size)) { name, body -> name + body }
        }
        // only some of the strings, as a riff can be written: each keeps its place in the tuning
        if (from.size != to.size) return staff
        val fromNames = stringNames(from).map { it.trim().lowercase() }
        var next = 0
        return namesOf(staff).zip(bodies) { name, body ->
            val string = (next..fromNames.lastIndex).firstOrNull { fromNames[it] == name } ?: return staff
            next = string + 1
            names[string] + body
        }
    }

    /** The names of the strings in [lines], in lower case; empty for one without a name */
    private fun namesOf(lines: List<String>): List<String> = lines.map { STRING_NAME.find(it)?.value.orEmpty().trim().lowercase() }

    /** [line] without its string's name */
    private fun bodyOf(line: String): String = line.substring(STRING_NAME.find(line)?.value?.length ?: 0)

    /** The first column of [line] that holds notes: just after its first bar, or 0 if it has none */
    fun firstColumn(line: String): Int = line.indexOf(BAR).let { if (it == -1) 0 else it + 1 }

    /** The lines of the staff that [line] is a string of (the run of string lines around it), or just [line] if it isn't one */
    fun staffOf(lines: List<String>, line: Int): IntRange {
        if (line !in lines.indices || !isStringLine(lines[line])) return line..line
        var first = line
        while (first > 0 && isStringLine(lines[first - 1])) first--
        var last = line
        while (last < lines.lastIndex && isStringLine(lines[last + 1])) last++
        return first..last
    }

    /** [cursor] kept on a cell with notes: inside [lines], and between the first and last columns of its line */
    fun clamp(lines: List<String>, cursor: StaffCursor): StaffCursor {
        if (lines.isEmpty()) return StaffCursor(0, 0)
        val line = cursor.line.coerceIn(lines.indices)
        val text = lines[line]
        val last = (lastColumn(text)).coerceAtLeast(firstColumn(text))
        return StaffCursor(line, cursor.column.coerceIn(firstColumn(text), last))
    }

    /**
     * Writes [fret] at the cursor. A column is inserted on every string if a two-digit fret's second cell is taken, and
     * between a new fret and one right beside it, which would read as a single fret (5 and 7 as 57).
     */
    fun writeFret(lines: List<String>, cursor: StaffCursor, fret: Int): StaffEdit = write(lines, cursor, fret.coerceAtLeast(0).toString())

    /** Writes one of [SYMBOLS] (or any single character) at the cursor */
    fun writeSymbol(lines: List<String>, cursor: StaffCursor, symbol: Char): StaffEdit = write(lines, cursor, symbol.toString())

    /** Clears both digits of a two-digit fret */
    fun clear(lines: List<String>, cursor: StaffCursor): StaffEdit = write(lines, cursor, FILLER.toString())

    /** Inserts an empty column at the cursor on every string of its staff */
    fun insertColumn(lines: List<String>, cursor: StaffCursor): StaffEdit = insert(lines, cursor, FILLER)

    /** Inserts a bar line at the cursor on every string of its staff, and moves the cursor past it */
    fun addBar(lines: List<String>, cursor: StaffCursor): StaffEdit = insert(lines, cursor, BAR).let { it.copy(cursor = it.cursor.copy(column = it.cursor.column + 1)) }

    /** Removes the column at the cursor from every string of its staff, unless it's the line's only column */
    fun deleteColumn(lines: List<String>, cursor: StaffCursor): StaffEdit {
        val at = clamp(lines, cursor)
        val staff = staffOf(lines, at.line)
        // keep at least one column to write in
        if (lastColumn(lines[at.line]) <= firstColumn(lines[at.line])) return StaffEdit(lines, at)
        val newLines = lines.mapIndexed { i, line ->
            if (i in staff && at.column < line.length) line.removeRange(at.column, at.column + 1) else line
        }
        return StaffEdit(newLines, clamp(newLines, at))
    }

    /**
     * Skips lines that aren't strings, such as the gap between two staves. Moving right past the last column adds one,
     * so a staff grows as it's written.
     */
    fun move(lines: List<String>, cursor: StaffCursor, columns: Int, strings: Int = 0): StaffEdit {
        val at = clamp(lines, cursor)
        var line = at.line
        val step = if (strings < 0) -1 else 1
        repeat(abs(strings)) {
            var next = line + step
            while (next in lines.indices && !isStringLine(lines[next])) next += step
            if (next in lines.indices) line = next
        }
        val target = StaffCursor(line, at.column + columns)
        if (columns > 0 && isStringLine(lines[line]) && target.column > lastColumn(lines[line])) {
            return insertColumn(lines, target.copy(column = lastColumn(lines[line]) + 1))
        }
        return StaffEdit(lines, clamp(lines, target))
    }

    /** The last column that holds notes: before the closing bar, if the line has one */
    private fun lastColumn(line: String): Int {
        val trimmed = line.trimEnd()
        return if (trimmed.endsWith(BAR) && trimmed.length - 1 >= firstColumn(line)) trimmed.length - 2 else trimmed.length - 1
    }

    /** Inserts [c] at the cursor on every string of its staff */
    private fun insert(lines: List<String>, cursor: StaffCursor, c: Char): StaffEdit {
        val at = clamp(lines, cursor).let { if (cursor.column > it.column) it.copy(column = cursor.column) else it }
        val staff = staffOf(lines, at.line)
        val newLines = lines.mapIndexed { i, line ->
            if (i in staff) line.padEnd(at.column).let { it.substring(0, at.column) + c + it.substring(at.column) } else line
        }
        return StaffEdit(newLines, at)
    }

    /** Writes [value] at the cursor, one character per cell, making room on every string when it needs it */
    private fun write(lines: List<String>, cursor: StaffCursor, value: String): StaffEdit {
        if (lines.isEmpty()) return StaffEdit(lines, StaffCursor(0, 0))
        var current = lines
        var at = clamp(current, cursor)
        // the cursor is on a bar (or there's no room): make a column for the note
        if (current[at.line].getOrNull(at.column).let { it == null || it == BAR }) {
            current = insert(current, at, FILLER).lines
        }
        val isFret = value.first().isDigit()
        // over a digit, it may be one half of a two-digit fret that's being changed
        val overEmpty = current[at.line][at.column] == FILLER
        if (isFret && overEmpty && current[at.line].getOrNull(at.column - 1)?.isDigit() == true) {
            current = insert(current, at, FILLER).lines
            at = at.copy(column = at.column + 1)
        }
        var text = current[at.line]
        // writing over a two-digit fret clears its second digit
        if (text[at.column].isDigit() && text.getOrNull(at.column + 1)?.isDigit() == true) {
            text = text.replaceRange(at.column + 1, at.column + 2, FILLER.toString())
        }
        val cells = value.length
        if (cells > 1) {
            val next = text.getOrNull(at.column + 1)
            if (next == null || next != FILLER) {
                // no room on this string: widen the column on every string
                current = current.toMutableList().also { it[at.line] = text }
                current = insert(current, at.copy(column = at.column + 1), FILLER).lines
                text = current[at.line]
            }
        }
        text = text.replaceRange(at.column, at.column + cells, value)
        current = current.toMutableList().also { it[at.line] = text }
        if (isFret && (overEmpty || cells > 1) && text.getOrNull(at.column + cells)?.isDigit() == true) {
            current = insert(current, at.copy(column = at.column + cells), FILLER).lines
        }
        return StaffEdit(current, at)
    }
}
