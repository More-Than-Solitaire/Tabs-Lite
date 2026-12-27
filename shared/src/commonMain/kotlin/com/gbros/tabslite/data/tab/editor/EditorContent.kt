package com.gbros.tabslite.data.tab.editor

/** Lines keep the block they were parsed from, so writing the content back gives the same blocks. */
data class LineOrigin(val block: Int, val inTab: Boolean)

/** A line of the document and the block it belongs to */
data class DocLine(val line: EditorLine, val origin: LineOrigin)

/** A place in the document: a line, and a character in it */
data class DocPosition(val line: Int, val column: Int)

/** Which chord of the document it is: the [chordIndex]th of [line] */
data class ChordPlace(val line: Int, val chordIndex: Int)

/** [start] is never after [end]. */
data class DocSelection(val start: DocPosition, val end: DocPosition = start)

/** Text copied or cut in the editor with the chords above it, which the system's clipboard doesn't keep */
data class CopiedText(
    /** The content it was copied from, to tell a cut from a later edit */
    val from: EditorContent,
    /** Where it was in [from] */
    val selection: DocSelection,
    /** The lines copied, the first and last only as far as they were selected */
    val lines: List<DocLine>,
) {
    /** What the system's clipboard has */
    val text: String get() = lines.joinToString("\n") { it.line.text }
}

/** What [EditorContent.editSection] needs to tell whether an edit cut or pasted [copied] */
data class ClipState(
    /** The text copied or cut last */
    val copied: CopiedText,
    /** What was selected before the edit, or null if nothing had the cursor */
    val selection: DocSelection?,
    /** Where the cursor is after the edit, as an offset in the section's new text */
    val cursor: Int,
)

/** Lines are `[start, end)`; a text section after the last staff can be empty, to give somewhere to type below it. */
data class EditorSection(val kind: Kind, val start: Int, val end: Int) {
    /** Whether a section is text or tablature (a staff) */
    enum class Kind { Text, Staff }
}

/** Text is edited a whole section at a time ([editSection]), as a text field reports it. */
data class EditorContent(val lines: List<DocLine>) {

    /** The lines split into text and staff sections, in order */
    val sections: List<EditorSection> = buildSections(lines)

    /** In order of first appearance */
    val usedChords: List<String>
        get() = lines.flatMap { (it.line as? ChordLine)?.chords.orEmpty().map { chord -> chord.name } }.distinct()

    /** The text of a section, its lines joined with line breaks */
    fun textOf(section: EditorSection): String = lines.subList(section.start, section.end).joinToString("\n") { it.line.text }

    /** The index of the section [position] is in, or null if there's none */
    fun sectionIndexOf(position: DocPosition): Int? {
        val index = sections.indexOfFirst { position.line >= it.start && position.line < it.end }
        if (index != -1) return index
        // an empty section is where its own position is
        return sections.indexOfFirst { it.start == it.end && it.start == position.line }.takeIf { it != -1 }
    }

    /** The offset of [position] in the text of [section] (see [textOf]) */
    fun offsetIn(section: EditorSection, position: DocPosition): Int {
        var offset = 0
        for (i in section.start until position.line.coerceAtMost(section.end)) offset += lines[i].line.text.length + 1
        val lineLength = lines.getOrNull(position.line)?.line?.text?.length ?: 0
        return offset + position.column.coerceIn(0, lineLength)
    }

    /** The position of [offset] in the text of [section] */
    fun positionIn(section: EditorSection, offset: Int): DocPosition = positionIn(textOf(section), section.start, offset)

    /**
     * Keeps each chord above the character it was placed on. Lines that turn into tablature (or stop being tablature)
     * move to the matching kind of section. With [clip], text that was cut and pasted takes its chords along. [cursor] is
     * where the cursor is after the edit, as an offset in [newText], or null if that isn't known.
     */
    fun editSection(sectionIndex: Int, newText: String, clip: ClipState? = null, cursor: Int? = null): EditorContent {
        val section = sections.getOrNull(sectionIndex) ?: return this
        val known = clip?.let { clipEdit(section, newText, it) }
        // the chords of the text that was cut or pasted over go with it
        val source = if (known == null || known.start == known.end) this else withoutChords(DocSelection(positionIn(section, known.start), positionIn(section, known.end)))
        val old = source.lines.subList(section.start, section.end)
        val newOrigin = if (old.isEmpty()) neighbourOrigin(section.start) else newTabBlock()
        val edited = editLines(old, newText, newOrigin, known, cursor).map { reclassify(it) }
        return EditorContent(lines.subList(0, section.start) + edited + lines.subList(section.end, lines.size))
    }

    /** The text of [selection] with its chords, or null if it has none (then the system's clipboard is enough) */
    fun copyText(selection: DocSelection): CopiedText? {
        val (start, end) = selection
        if (start.line < 0 || end.line >= lines.size) return null
        val copied = (start.line..end.line).map { i ->
            val line = lines[i].line
            val from = if (i == start.line) start.column.coerceIn(0, line.text.length) else 0
            val to = if (i == end.line) end.column.coerceIn(from, line.text.length) else line.text.length
            val text = line.text.substring(from, to)
            lines[i].copy(
                line = when (line) {
                    is RawLine -> RawLine(text)
                    is ChordLine -> ChordLine(text, line.chords.filter { isCopied(it, line.text, from, to) }.map { it.copy(offset = it.offset - from) })
                }
            )
        }
        return if (copied.any { chordsIn(it).isNotEmpty() }) CopiedText(this, selection, copied) else null
    }

    /** This content with [selection] deleted, or cut if it's what was [copied] (its chords then go too) */
    fun withoutText(selection: DocSelection, copied: CopiedText? = null): EditorContent {
        val index = sectionIndexOf(selection.start) ?: return this
        val section = sections[index]
        val start = offsetIn(section, selection.start)
        val end = offsetIn(section, selection.end)
        return editSection(index, textOf(section).removeRange(start, end), copied?.let { ClipState(it, selection, start) }, cursor = start)
    }

    /** This content without the chords of [selection] */
    private fun withoutChords(selection: DocSelection): EditorContent = EditorContent(
        lines.mapIndexed { i, docLine ->
            val line = docLine.line
            if (i !in selection.start.line..selection.end.line || line !is ChordLine) return@mapIndexed docLine
            val from = if (i == selection.start.line) selection.start.column else 0
            val to = if (i == selection.end.line) selection.end.column else line.text.length
            docLine.copy(line = line.copy(chords = line.chords.filterNot { isCopied(it, line.text, from, to) }))
        }
    )

    /** The edit that made [section]'s text [newText], if it cut or pasted what was copied; otherwise null */
    private fun clipEdit(section: EditorSection, newText: String, clip: ClipState): KnownEdit? {
        val oldText = textOf(section)
        fun offsetsOf(selection: DocSelection): Pair<Int, Int>? =
            if (selection.start.line < section.start || selection.end.line >= section.end) null
            else offsetIn(section, selection.start) to offsetIn(section, selection.end)

        if (clip.copied.from === this) {
            offsetsOf(clip.copied.selection)?.let { (start, end) ->
                if (newText == oldText.removeRange(start, end)) return KnownEdit(start, end, emptyList())
            }
        }

        val text = clip.copied.text
        val start = clip.cursor - text.length
        val end = oldText.length - (newText.length - clip.cursor)
        // a single letter is more likely typed than pasted
        if (text.length < 2 || start < 0 || end !in start..oldText.length) return null
        if (newText != oldText.replaceRange(start, end, text)) return null
        // finishing a word that was copied also ends with its text; only a paste replaces what was selected, or nothing
        if (start != end && clip.selection?.let(::offsetsOf) != start to end) return null
        return KnownEdit(start, end, clip.copied.lines)
    }

    /**
     * The chord above the letter after [cursor] (or past the end of its line, if the cursor is there), or else above the
     * one before it, as a tap on a letter can put the cursor at either side; null if there's none
     */
    fun chordAt(cursor: DocPosition): ChordPlace? {
        val line = lines.getOrNull(cursor.line)?.line as? ChordLine ?: return null
        val index = line.chords.indexOfFirst { it.offset.coerceAtMost(line.text.length) == cursor.column }.takeIf { it != -1 }
            ?: line.chords.indexOfFirst { letterUnder(line.text, it)?.last == cursor.column - 1 }
        return if (index == -1) null else ChordPlace(cursor.line, index)
    }

    /** Whether the edit that made [section]'s text [newText], leaving the cursor at [newCursor], deleted the letter under [chord], and maybe more */
    fun deletesLetterUnder(chord: ChordPlace, section: EditorSection, newText: String, newCursor: Int): Boolean {
        val line = lines.getOrNull(chord.line)?.line as? ChordLine ?: return false
        val letter = line.chords.getOrNull(chord.chordIndex)?.let { letterUnder(line.text, it) } ?: return false
        val lineStart = offsetIn(section, DocPosition(chord.line, 0))
        val oldText = textOf(section)
        val end = newCursor + oldText.length - newText.length
        return newCursor <= lineStart + letter.first && end > lineStart + letter.last && newText == oldText.removeRange(newCursor, end)
    }

    /** Where the cursor goes for [chord]: before the letter it's above, or at the end of its line; null if there's no such chord */
    fun cursorAt(chord: ChordPlace): DocPosition? {
        val line = lines.getOrNull(chord.line)?.line as? ChordLine ?: return null
        val offset = line.chords.getOrNull(chord.chordIndex)?.offset ?: return null
        return DocPosition(chord.line, offset.coerceAtMost(line.text.length))
    }

    /** Adds chord [name] at [column] of [line]; nothing changes if [line] isn't text or the name is empty once cleaned */
    fun addChord(line: Int, column: Int, name: String): EditorContent {
        val cleanName = sanitizeChordName(name)
        if (cleanName.isEmpty()) return this
        return chordsAbove(line).updateChordLine(line) { it.copy(chords = (it.chords + PlacedChord(characterStart(it.text, column.coerceAtLeast(0)), cleanName)).sortedBy { c -> c.offset }) }
    }

    /**
     * This content with a line of text to put a chord on, and where on it: [position] itself if it's on text, or else the
     * line below its staff (a new one, unless an empty one is there already) or a new line at the end.
     */
    fun withTextLineAt(position: DocPosition): Pair<EditorContent, DocPosition> {
        val current = lines.getOrNull(position.line)?.line
        if (current is ChordLine) return this to position
        val at = if (current == null) lines.size else indexBelow(position.line)
        val below = lines.getOrNull(at)?.line
        if (below is ChordLine && below.isBlank) return this to DocPosition(at, 0)
        val newLines = lines.toMutableList().apply { add(at, DocLine(ChordLine(""), neighbourOrigin(at))) }
        return EditorContent(newLines) to DocPosition(at, 0)
    }

    /**
     * Adds chord [name] at [cursor], and returns where the cursor goes. Lyrics can be typed under a chord, so the cursor
     * stays, but after another chord with no words between them it's a row of chords: the cursor goes past each one.
     */
    fun addChordAtCursor(cursor: DocPosition, name: String): Pair<EditorContent, DocPosition> {
        val cleanName = sanitizeChordName(name)
        val chordLine = lines.getOrNull(cursor.line)?.line as? ChordLine
        val row = chordLine?.let(::chordRow).orEmpty()
        val before = row.count { it.offset <= cursor.column }
        if (cleanName.isEmpty() || chordLine == null || before == 0) return addChord(cursor.line, cursor.column, name) to cursor
        val spread = spread(row.take(before) + PlacedChord(cursor.column, cleanName) + row.drop(before))
        return updateChordLine(cursor.line) { it.withRow(spread) } to cursor.copy(column = endOf(spread[before]))
    }

    /**
     * Makes room under each chord of the row [cursor] is in, so the cursor can get to where the chords are drawn: a
     * crowded row is drawn wider than its text. Returns where the cursor goes; past the row if it was at the line's end.
     */
    fun spreadChordRow(cursor: DocPosition): Pair<EditorContent, DocPosition> {
        val chordLine = lines.getOrNull(cursor.line)?.line as? ChordLine ?: return this to cursor
        val row = chordRow(chordLine)
        if (row.size < 2 || cursor.column < row.first().offset) return this to cursor
        val spread = chordLine.withRow(spread(row))
        if (spread == chordLine) return this to cursor
        val chordAtCursor = row.indexOfFirst { it.offset == cursor.column }
        val column = when {
            cursor.column >= chordLine.text.length -> spread.text.length
            chordAtCursor != -1 -> chordRow(spread)[chordAtCursor].offset
            else -> cursor.column
        }
        return updateChordLine(cursor.line) { spread } to cursor.copy(column = column)
    }

    /**
     * What Backspace does just after a chord in a row, which the text field reports as [newText] with the cursor at
     * [newCursor]: deletes the chord and its space, rather than one of the spaces or the line break. Returns where the
     * cursor goes, or null if this edit isn't that.
     */
    fun backspaceChord(sectionIndex: Int, newText: String, selection: DocSelection?, newCursor: Int): Pair<EditorContent, DocPosition>? {
        val section = sections.getOrNull(sectionIndex) ?: return null
        val cursor = selection?.start?.takeIf { it == selection.end && it.line in section.start until section.end } ?: return null
        val offset = offsetIn(section, cursor)
        if (offset == 0 || newCursor != offset - 1 || newText != textOf(section).removeRange(offset - 1, offset)) return null

        val chordLine = lines[cursor.line].line as? ChordLine ?: return null
        val row = chordRow(chordLine)
        val wordless = chordLine.text.isBlank()
        // after words, a single chord is above where the next word goes, so its spaces are deleted like any others
        if (row.size < 2 && !wordless) return null
        val chord = row.lastOrNull { it.offset < cursor.column }?.takeIf { cursor.column <= endOf(it) }
            ?: row.lastOrNull { wordless && it.offset == cursor.column && row.first().offset == cursor.column }
            ?: return null
        val removed = cursor.column - chord.offset
        val edited = chordLine.copy(
            text = chordLine.text.removeRange(chord.offset, cursor.column),
            chords = chordLine.chords.filter { it !== chord }.map { if (it.offset >= cursor.column) it.copy(offset = it.offset - removed) else it },
        )
        return updateChordLine(cursor.line) { edited } to cursor.copy(column = chord.offset)
    }

    /** The end of the content, always in a text section */
    fun end(): DocPosition = sections.last().let { positionIn(it, textOf(it).length) }

    /** Renames the chord at [chordIndex] on [line]; nothing changes if the name is empty once cleaned */
    fun renameChord(line: Int, chordIndex: Int, name: String): EditorContent {
        val cleanName = sanitizeChordName(name)
        if (cleanName.isEmpty()) return this
        return updateChordLine(line) {
            if (chordIndex !in it.chords.indices) it else it.copy(chords = it.chords.mapIndexed { i, c -> if (i == chordIndex) c.copy(name = cleanName) else c })
        }
    }

    /**
     * A chord that lands on another chord's column pushes it, and any in the way of that one, further in the same
     * direction. If a chord pushed left would go below column zero, nothing moves.
     */
    fun moveChord(line: Int, chordIndex: Int, delta: Int): EditorContent = updateChordLine(line) {
        if (chordIndex !in it.chords.indices || delta == 0) {
            it
        } else {
            val offsets = it.chords.map { c -> c.offset }.toMutableList()
            offsets[chordIndex] = (offsets[chordIndex] + delta).coerceAtLeast(0)
            if (delta > 0) {
                offsets[chordIndex] = characterEnd(it.text, offsets[chordIndex])
                for (i in chordIndex + 1 until offsets.size) offsets[i] = characterEnd(it.text, maxOf(offsets[i], offsets[i - 1] + 1))
            } else {
                offsets[chordIndex] = characterStart(it.text, offsets[chordIndex])
                for (i in chordIndex - 1 downTo 0) offsets[i] = characterStart(it.text, minOf(offsets[i], offsets[i + 1] - 1))
            }
            if (offsets.any { o -> o < 0 }) it
            else it.copy(chords = it.chords.mapIndexed { i, c -> c.copy(offset = offsets[i]) }.sortedBy { c -> c.offset })
        }
    }

    /**
     * A chord already at that column, and any in the way of that one, are pushed right. Nothing moves if [to] isn't
     * on a line of text.
     */
    fun moveChordTo(line: Int, chordIndex: Int, to: DocPosition): EditorContent {
        val chord = (lines.getOrNull(line)?.line as? ChordLine)?.chords?.getOrNull(chordIndex) ?: return this
        if (lines.getOrNull(to.line)?.line !is ChordLine) return this
        val column = to.column.coerceAtLeast(0)
        if (to.line == line && column == chord.offset) return this
        return removeChord(line, chordIndex).chordsAbove(to.line).updateChordLine(to.line) {
            val (before, after) = it.chords.partition { c -> c.offset < column }
            var free = column + 1
            it.copy(chords = before + chord.copy(offset = column) + after.map { c ->
                c.copy(offset = maxOf(c.offset, free)).also { pushed -> free = pushed.offset + 1 }
            })
        }
    }

    /** Removes the chord at [chordIndex] on [line] */
    fun removeChord(line: Int, chordIndex: Int): EditorContent = updateChordLine(line) {
        if (chordIndex !in it.chords.indices) it else it.copy(chords = it.chords.filterIndexed { i, _ -> i != chordIndex })
    }

    /**
     * On [line] if it's empty, otherwise on a new line below it (or below its whole staff). An empty line follows the heading to write the
     * section in; returns its position.
     */
    fun insertSectionHeader(line: Int, name: String): Pair<EditorContent, DocPosition> {
        val origin = textOrigin(line)
        val header = DocLine(ChordLine("[$name]"), origin)
        val empty = DocLine(ChordLine(""), origin)
        val current = lines.getOrNull(line)
        val newLines = lines.toMutableList()
        val headerAt = if (current != null && current.line.isBlank) {
            newLines[line] = header
            line
        } else {
            indexBelow(line).also { newLines.add(it, header) }
        }
        newLines.add(headerAt + 1, empty)
        return EditorContent(newLines) to DocPosition(headerAt + 1, 0)
    }

    /** Below [line], or below its whole staff if it's in one. Returns the position at the start of the new staff's first line. */
    fun insertStaff(line: Int, staff: List<String>): Pair<EditorContent, DocPosition> {
        val at = indexBelow(line)
        val origin = lines.getOrNull(line)?.origin?.takeIf { it.inTab } ?: newTabBlock()
        // staves without an empty line between them count as one, so writing in either would change both
        val gap = DocLine(ChordLine(""), origin)
        val gapBefore = if (isStaffLine(lines, at - 1)) listOf(gap) else emptyList()
        val gapAfter = if (isStaffLine(lines, at)) listOf(gap) else emptyList()
        val newLines = lines.toMutableList().apply { addAll(at, gapBefore + staff.map { DocLine(RawLine(it), origin) } + gapAfter) }
        return EditorContent(newLines) to DocPosition(at + gapBefore.size, 0)
    }

    /** Where a line inserted below [line] goes: after the whole staff if [line] is in one */
    private fun indexBelow(line: Int): Int {
        var index = (line + 1).coerceIn(0, lines.size)
        if (isStaffLine(lines, line)) while (isStaffLine(lines, index)) index++
        return index
    }

    /** One for one, as tablature (raw lines). Each line keeps its block. */
    fun replaceLines(start: Int, texts: List<String>): EditorContent {
        val newLines = lines.toMutableList()
        texts.forEachIndexed { i, text ->
            val index = start + i
            if (index in newLines.indices) newLines[index] = newLines[index].copy(line = RawLine(text))
        }
        return EditorContent(newLines)
    }

    /** The staves at [sectionIndex], or all of them if it's null, changed from the strings [from] to [to] as [TabStaff.renameStrings] does */
    fun renameStrings(from: List<String>, to: List<String>, sectionIndex: Int? = null): EditorContent = EditorContent(
        sections.flatMapIndexed { index, section ->
            val old = lines.subList(section.start, section.end)
            if (section.kind != EditorSection.Kind.Staff || (sectionIndex != null && sectionIndex != index)) return@flatMapIndexed old
            val texts = TabStaff.renameStrings(old.map { it.line.text }, from, to)
            texts.mapIndexed { i, text ->
                val origin = if (texts.size == old.size) old[i].origin else old.first().origin
                DocLine(if (text.isBlank()) ChordLine(text) else RawLine(text), origin)
            }
        }
    )

    /** Whether a staff other than the one at [sectionIndex] has notes written in it */
    fun hasNotesOutside(sectionIndex: Int): Boolean = sections.withIndex().any { (index, section) ->
        index != sectionIndex && section.kind == EditorSection.Kind.Staff && TabStaff.hasNotes(lines.subList(section.start, section.end).map { it.line.text })
    }

    /** Removes the lines from [start] up to, not including, [end]; nothing changes if that isn't a valid range */
    fun removeLines(start: Int, end: Int): EditorContent {
        if (start !in 0..end || end > lines.size) return this
        return EditorContent(lines.subList(0, start) + lines.subList(end, lines.size))
    }

    /**
     * Puts [removed] back where it was: at [index] of [afterRemoval], the content just after it was removed, which may
     * have been edited since. Returns where it is now too.
     */
    fun restoreLines(index: Int, removed: List<DocLine>, afterRemoval: EditorContent): Pair<EditorContent, Int> {
        val unchangedBefore = lines.zip(afterRemoval.lines).takeWhile { (now, then) -> now.line == then.line }.size
        // with an edit above it, its place is counted from the end instead
        val at = if (index <= unchangedBefore) index else (lines.size - (afterRemoval.lines.size - index)).coerceAtLeast(unchangedBefore)
        return EditorContent(lines.subList(0, at) + removed + lines.subList(at, lines.size)) to at
    }

    /** The content as a [TabDocument], each run of lines from the same block in one block */
    fun toDocument(): TabDocument {
        if (lines.isEmpty()) return TabDocument.empty()
        val blocks = mutableListOf<EditorBlock>()
        var current = mutableListOf<EditorLine>()
        var origin = lines.first().origin
        lines.forEach { docLine ->
            if (docLine.origin != origin) {
                blocks.add(EditorBlock(origin.inTab, current))
                current = mutableListOf()
                origin = docLine.origin
            }
            current.add(docLine.line)
        }
        blocks.add(EditorBlock(origin.inTab, current))
        return TabDocument(blocks)
    }

    /** Changes [line] with [transform]; nothing changes if it isn't a line of text */
    private fun updateChordLine(line: Int, transform: (ChordLine) -> ChordLine): EditorContent {
        val docLine = lines.getOrNull(line) ?: return this
        val chordLine = docLine.line as? ChordLine ?: return this
        return EditorContent(lines.toMutableList().apply { set(line, docLine.copy(line = transform(chordLine))) })
    }

    /** The block of [line], or for a line past the end, the one [neighbourOrigin] picks */
    private fun textOrigin(line: Int): LineOrigin = lines.getOrNull(line)?.origin ?: neighbourOrigin(line)

    /** For lines added at [index]: the block of the line before if it's a `[tab]` block, or else a new `[tab]` block */
    private fun neighbourOrigin(index: Int): LineOrigin =
        lines.getOrNull(index - 1)?.origin?.takeIf { it.inTab } ?: newTabBlock()

    /** A `[tab]` block no line is in yet */
    private fun newTabBlock(): LineOrigin = LineOrigin(nextBlockId(), inTab = true)

    /**
     * Puts [line] in a `[tab]` block for its first chord: outside one the tab screen would put the chord between the
     * words, not above them. A line that already has chords between its words stays as it is.
     */
    private fun chordsAbove(line: Int): EditorContent {
        val docLine = lines.getOrNull(line) ?: return this
        if (docLine.origin.inTab || (docLine.line as? ChordLine)?.chords?.isEmpty() != true) return this
        return EditorContent(lines.toMutableList().apply { set(line, docLine.copy(origin = newTabBlock())) })
    }

    /** A block number no line has yet */
    private fun nextBlockId(): Int = (lines.maxOfOrNull { it.origin.block } ?: -1) + 1

    /**
     * A line that now looks like tablature becomes a raw line (in a `[tab]` block, so the tab screen keeps it
     * aligned), and a raw line that no longer does is read for chords again
     */
    private fun reclassify(docLine: DocLine): DocLine {
        val line = docLine.line
        return when {
            line is ChordLine && TabMarkup.isTablatureLine(line.text) -> {
                val origin = if (docLine.origin.inTab) docLine.origin else newTabBlock()
                DocLine(RawLine(TabMarkup.serializeLine(line)), origin)
            }
            line is RawLine && !TabMarkup.isTablatureLine(line.text) -> docLine.copy(line = TabMarkup.parseLine(line.text))
            else -> docLine
        }
    }

    /** An edit whose place is known, rather than worked out from the text: `[start, end)` of the old text became [pasted] */
    internal data class KnownEdit(val start: Int, val end: Int, val pasted: List<DocLine>)

    companion object {
        /** Empty columns after each chord in a row, enough that none is drawn wider than its room */
        private const val ROW_GAP = 2

        /** The chords of [line] with no words under or after them, in order */
        private fun chordRow(line: ChordLine): List<PlacedChord> {
            val wordsEnd = line.text.trimEnd().length
            return line.chords.filter { it.offset >= wordsEnd }
        }

        /** The columns of the letter of [text] that [chord] is above, or null if it's above a space or past the end */
        private fun letterUnder(text: String, chord: PlacedChord): IntRange? =
            if (text.getOrNull(chord.offset)?.isWhitespace() != false) null else chord.offset until characterEnd(text, chord.offset + 1)

        /** The first column after [chord]'s room in a row */
        private fun endOf(chord: PlacedChord): Int = chord.offset + chord.name.length + ROW_GAP

        /** [row] with each chord moved right as far as the one before needs */
        private fun spread(row: List<PlacedChord>): List<PlacedChord> {
            var free = 0
            return row.map { chord -> chord.copy(offset = maxOf(chord.offset, free)).also { free = endOf(it) } }
        }

        /** This line with its row of chords replaced by [row], and spaces to the end of it */
        private fun ChordLine.withRow(row: List<PlacedChord>): ChordLine =
            copy(text = text.padEnd(endOf(row.last())), chords = chords.dropLast(chordRow(this).size) + row)

        /** The chords of [docLine]; none if it's tablature or null */
        private fun chordsIn(docLine: DocLine?): List<PlacedChord> = (docLine?.line as? ChordLine)?.chords.orEmpty()

        /** Whether [chord], on a line with [text], is above its characters `[from, to)`; one past the last character goes with that character */
        private fun isCopied(chord: PlacedChord, text: String, from: Int, to: Int): Boolean =
            chord.offset >= from && (chord.offset < to || to == text.length)

        /** Whether [column] of [text] is between the two halves of a character outside the BMP, as an emoji; a chord written there would break it */
        private fun splitsCharacter(text: String, column: Int): Boolean = column in 1 until text.length && text[column].isLowSurrogate() && text[column - 1].isHighSurrogate()

        /** [column], or the start of the character of [text] it's in the middle of */
        private fun characterStart(text: String, column: Int): Int = if (splitsCharacter(text, column)) column - 1 else column

        /** [column], or the end of the character of [text] it's in the middle of */
        private fun characterEnd(text: String, column: Int): Int = if (splitsCharacter(text, column)) column + 1 else column

        /** [document]'s lines, each with the block it's in */
        fun fromDocument(document: TabDocument): EditorContent = EditorContent(
            document.blocks.flatMapIndexed { index, block -> block.lines.map { DocLine(it, LineOrigin(index, block.inTab)) } }
        )

        /** [content], in the app's tab markup, ready to edit */
        fun fromMarkup(content: String): EditorContent = fromDocument(TabMarkup.parse(content))

        /** Whether [lines] has a line of tablature at [index]; false if [index] is outside them */
        private fun isStaffLine(lines: List<DocLine>, index: Int): Boolean =
            (lines.getOrNull(index)?.line as? RawLine)?.let { TabMarkup.isTablatureLine(it.text) } ?: false

        /** A text section follows a staff at the end of the document, so there's always somewhere to type after it. */
        private fun buildSections(lines: List<DocLine>): List<EditorSection> {
            val staff = BooleanArray(lines.size) { isStaffLine(lines, it) }
            // empty lines between two staff lines join the staff
            var i = 0
            while (i < lines.size) {
                if (!staff[i] && lines[i].line.isBlank && i > 0 && staff[i - 1]) {
                    var j = i
                    while (j < lines.size && !staff[j] && lines[j].line.isBlank) j++
                    if (j < lines.size && staff[j]) for (k in i until j) staff[k] = true
                    i = j
                } else {
                    i++
                }
            }

            val sections = mutableListOf<EditorSection>()
            var start = 0
            for (index in 1..lines.size) {
                if (index == lines.size || staff[index] != staff[start]) {
                    sections.add(EditorSection(if (staff[start]) EditorSection.Kind.Staff else EditorSection.Kind.Text, start, index))
                    start = index
                }
            }
            if (sections.isEmpty() || sections.last().kind == EditorSection.Kind.Staff) {
                sections.add(EditorSection(EditorSection.Kind.Text, lines.size, lines.size))
            }
            return sections
        }

        /** The position of [offset] in [text], whose first line is line [firstLine] of the document */
        fun positionIn(text: String, firstLine: Int, offset: Int): DocPosition {
            val at = offset.coerceIn(0, text.length)
            var line = 0
            var lineStart = 0
            for (i in 0 until at) {
                if (text[i] == '\n') {
                    line++
                    lineStart = i + 1
                }
            }
            return DocPosition(firstLine + line, at - lineStart)
        }

        /**
         * Chords inside the replaced text are dropped if it spanned a line break, or otherwise move to its start.
         *
         * A line stays in the block of the text it keeps: a `[tab]` block if it joins lines of both kinds, as outside
         * one the tab screen would put its chords between the words. New text goes in the `[tab]` block it's next to,
         * or else in [newOrigin]. [known] says where the edit is, if that needn't be worked out from the text and [cursor].
         */
        internal fun editLines(old: List<DocLine>, newText: String, newOrigin: LineOrigin, known: KnownEdit? = null, cursor: Int? = null): List<DocLine> {
            val oldText = old.joinToString("\n") { it.line.text }
            if (oldText == newText && old.isNotEmpty()) return old
            val newTexts = newText.split('\n')
            if (old.isEmpty()) return newTexts.mapIndexed { i, text -> DocLine(ChordLine(text, chordsIn(known?.pasted?.getOrNull(i))), newOrigin) }

            val (prefix, suffix) = if (known != null) known.start to oldText.length - known.end else commonAffix(oldText, newText, cursor)
            val oldEnd = oldText.length - suffix
            val newEnd = newText.length - suffix

            val start = positionIn(oldText, 0, prefix)
            val oldStop = positionIn(oldText, 0, oldEnd)
            val newStop = positionIn(newText, 0, newEnd)
            val first = start.line
            val replacedSpansLines = oldText.substring(prefix, oldEnd).contains('\n')
            val startsAtLineEnd = start.column == old[first].line.text.length

            val chordsByLine = List(newStop.line - first + 1) { mutableListOf<PlacedChord>() }
            fun chordsOf(i: Int) = chordsIn(old[i])
            // typing at the end of a line puts the text under a chord there
            val endChordsStay = startsAtLineEnd && first == oldStop.line

            if (known != null) {
                // its place is certain, so the chords around it can't be mistaken for ones in it
                chordsByLine[0] += chordsOf(first).filter { it.offset < start.column || endChordsStay }
                if (!endChordsStay) {
                    chordsByLine.last() += chordsOf(oldStop.line).filter { it.offset >= oldStop.column }
                        .map { it.copy(offset = it.offset - oldStop.column + newStop.column) }
                }
                known.pasted.forEachIndexed { i, line ->
                    chordsByLine[i] += chordsIn(line).map { if (i == 0) it.copy(offset = it.offset + start.column) else it }
                }
            } else if (first == oldStop.line && first == newStop.line) {
                chordsByLine[0] += shiftChords(old[first].line.text, newTexts[first], chordsOf(first), start.column, old[first].line.text.length - oldStop.column)
            } else {
                for (i in first..oldStop.line) {
                    chordsOf(i).forEach { chord ->
                        when {
                            i == first && chord.offset < start.column -> chordsByLine[0] += chord
                            i == first && startsAtLineEnd -> chordsByLine[0] += chord
                            i == oldStop.line && chord.offset >= oldStop.column ->
                                chordsByLine.last() += chord.copy(offset = chord.offset - oldStop.column + newStop.column)
                            !replacedSpansLines -> chordsByLine[0] += chord.copy(offset = start.column)
                        }
                    }
                }
            }

            val firstOrigin = old[first].origin
            val lastOrigin = old[oldStop.line].origin
            val keepsStart = old[first].line.text.take(start.column).isNotBlank() ||
                chordsOf(first).any { it.offset < start.column || startsAtLineEnd }
            val keepsEnd = old[oldStop.line].line.text.drop(oldStop.column).isNotBlank() ||
                (!endChordsStay && chordsOf(oldStop.line).any { it.offset >= oldStop.column })
            fun originOf(i: Int, line: EditorLine): LineOrigin {
                val kept = listOfNotNull(firstOrigin.takeIf { i == first && keepsStart }, lastOrigin.takeIf { i == newStop.line && keepsEnd })
                if (kept.isNotEmpty()) return kept.find { it.inTab } ?: kept.first()
                // an empty line is only a gap, wherever it is
                if (line.isBlank) return firstOrigin
                val pasted = known?.pasted?.getOrNull(i - first)
                if (pasted != null && !pasted.origin.inTab) {
                    return if (firstOrigin.inTab) LineOrigin(newOrigin.block + 1, inTab = false) else firstOrigin
                }
                return listOf(firstOrigin, lastOrigin).find { it.inTab } ?: newOrigin
            }
            val middle = (first..newStop.line).map { i ->
                val previous = old.getOrNull(i)?.line?.takeIf { i <= oldStop.line }
                val chords = chordsByLine[i - first].sortedBy { it.offset }
                // raw lines (tablature) stay raw; whether they still are tablature is decided afterwards
                val line = if (previous is RawLine && chords.isEmpty()) RawLine(newTexts[i]) else ChordLine(newTexts[i], chords)
                DocLine(line, originOf(i, line))
            }
            return old.subList(0, first) + middle + old.subList(oldStop.line + 1, old.size)
        }
    }
}

