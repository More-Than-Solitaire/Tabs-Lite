package com.gbros.tabslite.data.tab.editor

import com.gbros.tabslite.data.tab.TablatureTranspose
import kotlin.math.abs

/**
 * A cell of tablature: [line] is a line of a staff section (one string of a staff) and [column] a character in it
 */
data class StaffCursor(val line: Int, val column: Int)

/**
 * A staff section after a change, and where the cursor is
 */
data class StaffEdit(val lines: List<String>, val cursor: StaffCursor)

/**
 * Editing tablature as a grid. A staff section's lines (see [EditorSection]) hold one or more staves; a staff is a
 * run of string lines (`e|--0--3--|`), one per string, lined up by character. Changes that affect a column
 * (inserting, deleting, widening for a two-digit fret) apply to every string of the staff, so it stays aligned.
 * Nothing assumes six strings: a staff has as many lines as its tuning has strings.
 */
object TabStaff {
    private const val FILLER = '-'
    private const val BAR = '|'

    /**
     * Symbols a cell can hold besides fret numbers: hammer-on, pull-off, slides, bend, release, vibrato, muted
     */
    const val SYMBOLS = "hp/\\br~x"

    /**
     * Whether [line] is a string of a staff, and so editable as a grid
     */
    fun isStringLine(line: String): Boolean = TablatureTranspose.isStaffLine(line)

    /**
     * The names to write at the start of each string of a staff, highest string first as tab is written, from the
     * tuning's [strings] (lowest first). The top string is written in lower case when another string has the same
     * note, as in `e B G D A E`. Names are padded to the same width so the strings line up.
     */
    fun stringNames(strings: List<String>): List<String> {
        val names = strings.reversed().toMutableList()
        if (names.size > 1 && names.drop(1).any { it.equals(names[0], ignoreCase = true) }) names[0] = names[0].lowercase()
        val width = names.maxOfOrNull { it.length } ?: 0
        return names.map { it.padEnd(width) }
    }

    /**
     * An empty staff for strings named [names] (see [stringNames]), [width] columns wide
     */
    fun emptyStaff(names: List<String>, width: Int = 24): List<String> = names.map { it + BAR + FILLER.toString().repeat(width) + BAR }

    /**
     * The first column of [line] that holds notes: just after the bar following the string name
     */
    fun firstColumn(line: String): Int = line.indexOf(BAR).let { if (it == -1) 0 else it + 1 }

    /**
     * The lines of the staff that [line] is a string of: the run of string lines around it
     */
    fun staffOf(lines: List<String>, line: Int): IntRange {
        if (line !in lines.indices || !isStringLine(lines[line])) return line..line
        var first = line
        while (first > 0 && isStringLine(lines[first - 1])) first--
        var last = line
        while (last < lines.lastIndex && isStringLine(lines[last + 1])) last++
        return first..last
    }

    /**
     * Keep [cursor] on a cell with notes: inside the staff's lines and after the string names
     */
    fun clamp(lines: List<String>, cursor: StaffCursor): StaffCursor {
        if (lines.isEmpty()) return StaffCursor(0, 0)
        val line = cursor.line.coerceIn(lines.indices)
        val text = lines[line]
        val last = (lastColumn(text)).coerceAtLeast(firstColumn(text))
        return StaffCursor(line, cursor.column.coerceIn(firstColumn(text), last))
    }

    /**
     * Write [fret] at the cursor. A two-digit fret takes the cell after it too; if that cell is taken on this string
     * (by a note or a bar), a column is inserted on every string so the staff stays aligned. Writing over a
     * two-digit fret clears its second digit.
     */
    fun writeFret(lines: List<String>, cursor: StaffCursor, fret: Int): StaffEdit = write(lines, cursor, fret.coerceAtLeast(0).toString())

    /**
     * Write one of [SYMBOLS] (or any single character) at the cursor
     */
    fun writeSymbol(lines: List<String>, cursor: StaffCursor, symbol: Char): StaffEdit = write(lines, cursor, symbol.toString())

    /**
     * Clear the cell at the cursor back to a dash (both digits of a two-digit fret)
     */
    fun clear(lines: List<String>, cursor: StaffCursor): StaffEdit = write(lines, cursor, FILLER.toString())

    /**
     * Insert an empty column at the cursor on every string of its staff
     */
    fun insertColumn(lines: List<String>, cursor: StaffCursor): StaffEdit = insert(lines, cursor, FILLER)

    /**
     * Insert a bar line at the cursor on every string of its staff
     */
    fun addBar(lines: List<String>, cursor: StaffCursor): StaffEdit = insert(lines, cursor, BAR).let { it.copy(cursor = it.cursor.copy(column = it.cursor.column + 1)) }

    /**
     * Remove the column at the cursor from every string of its staff
     */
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
     * Move the cursor by [columns], and by [strings] strings (skipping lines that aren't strings, such as the gap
     * between two staves). Moving right past the last column adds one, so a staff grows as it's written.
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

    private fun insert(lines: List<String>, cursor: StaffCursor, c: Char): StaffEdit {
        val at = clamp(lines, cursor).let { if (cursor.column > it.column) it.copy(column = cursor.column) else it }
        val staff = staffOf(lines, at.line)
        val newLines = lines.mapIndexed { i, line ->
            if (i in staff) line.padEnd(at.column).let { it.substring(0, at.column) + c + it.substring(at.column) } else line
        }
        return StaffEdit(newLines, StaffCursor(at.line, at.column))
    }

    private fun write(lines: List<String>, cursor: StaffCursor, value: String): StaffEdit {
        if (lines.isEmpty()) return StaffEdit(lines, StaffCursor(0, 0))
        var current = lines
        var at = clamp(current, cursor)
        // the cursor is on a bar (or there's no room): make a column for the note
        if (current[at.line].getOrNull(at.column).let { it == null || it == BAR }) {
            current = insert(current, at, FILLER).lines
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
        at = StaffCursor(at.line, at.column)
        return StaffEdit(current, at)
    }
}
