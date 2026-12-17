package com.gbros.tabslite.data.tab.editor

/**
 * Which block of the stored markup a line belongs to: a `[tab]` block, or text between them. Lines keep the
 * block they were parsed from, so writing the content back gives the same blocks (see [EditorContent.toDocument]).
 */
data class LineOrigin(val block: Int, val inTab: Boolean)

/**
 * A line of the document and the block it belongs to
 */
data class DocLine(val line: EditorLine, val origin: LineOrigin)

/**
 * A place in the document: a line, and a character in it
 */
data class DocPosition(val line: Int, val column: Int)

/**
 * The cursor, or selected text, in the document. [start] is never after [end].
 */
data class DocSelection(val start: DocPosition, val end: DocPosition = start)

/**
 * A run of the document's lines that the editor shows as one piece: text to write in, or tablature, which keeps
 * its alignment and so can't wrap like text. Lines are `[start, end)`; a text section after the last staff can be
 * empty, to give somewhere to type below it.
 */
data class EditorSection(val kind: Kind, val start: Int, val end: Int) {
    enum class Kind { Text, Staff }
}

/**
 * The tab content as the one-document editor edits it: every line in order, split into text and tablature
 * [sections]. Text is edited a whole section at a time ([editSection]), as a text field reports it, and chords
 * stay above the character they were placed on.
 *
 * Convert from and to markup with [fromDocument] ([TabMarkup.parse]) and [toDocument] ([TabMarkup.serialize]).
 */
data class EditorContent(val lines: List<DocLine>) {

    val sections: List<EditorSection> = buildSections(lines)

    /**
     * The distinct chord names used anywhere, in order of first appearance
     */
    val usedChords: List<String>
        get() = lines.flatMap { (it.line as? ChordLine)?.chords.orEmpty().map { chord -> chord.name } }.distinct()

    /**
     * The text of a section, its lines joined with line breaks
     */
    fun textOf(section: EditorSection): String = lines.subList(section.start, section.end).joinToString("\n") { it.line.text }

    /**
     * The section a position is in, or null if there's none
     */
    fun sectionIndexOf(position: DocPosition): Int? {
        val index = sections.indexOfFirst { position.line >= it.start && position.line < it.end }
        if (index != -1) return index
        // an empty section is where its own position is
        return sections.indexOfFirst { it.start == it.end && it.start == position.line }.takeIf { it != -1 }
    }

    /**
     * The offset of [position] in the text of [section] (see [textOf])
     */
    fun offsetIn(section: EditorSection, position: DocPosition): Int {
        var offset = 0
        for (i in section.start until position.line.coerceAtMost(section.end)) offset += lines[i].line.text.length + 1
        val lineLength = lines.getOrNull(position.line)?.line?.text?.length ?: 0
        return offset + position.column.coerceIn(0, lineLength)
    }

    /**
     * The position of [offset] in the text of [section]
     */
    fun positionIn(section: EditorSection, offset: Int): DocPosition = positionIn(textOf(section), section.start, offset)

    /**
     * Replace the text of the section at [sectionIndex] with [newText], keeping each chord above the character it
     * was placed on. Lines that turn into tablature (or stop being tablature) move to the matching kind of section.
     */
    fun editSection(sectionIndex: Int, newText: String): EditorContent {
        val section = sections.getOrNull(sectionIndex) ?: return this
        val old = lines.subList(section.start, section.end)
        val newOrigin = old.firstOrNull()?.origin ?: neighbourOrigin(section.start)
        val edited = editLines(old, newText, newOrigin).map { reclassify(it) }
        return EditorContent(lines.subList(0, section.start) + edited + lines.subList(section.end, lines.size))
    }

    fun addChord(line: Int, column: Int, name: String): EditorContent {
        val cleanName = sanitizeChordName(name)
        if (cleanName.isEmpty()) return this
        return updateChordLine(line) { it.copy(chords = (it.chords + PlacedChord(column.coerceAtLeast(0), cleanName)).sortedBy { c -> c.offset }) }
    }

    fun renameChord(line: Int, chordIndex: Int, name: String): EditorContent {
        val cleanName = sanitizeChordName(name)
        if (cleanName.isEmpty()) return this
        return updateChordLine(line) {
            if (chordIndex !in it.chords.indices) it else it.copy(chords = it.chords.mapIndexed { i, c -> if (i == chordIndex) c.copy(name = cleanName) else c })
        }
    }

    /**
     * Move a chord by [delta] characters (negative moves left). Columns never go below zero. A chord that
     * lands on another chord's column pushes it, and any in the way of that one, further in the same
     * direction. If a chord pushed left would go below column zero, nothing moves.
     */
    fun moveChord(line: Int, chordIndex: Int, delta: Int): EditorContent = updateChordLine(line) {
        if (chordIndex !in it.chords.indices || delta == 0) {
            it
        } else {
            val offsets = it.chords.map { c -> c.offset }.toMutableList()
            offsets[chordIndex] = (offsets[chordIndex] + delta).coerceAtLeast(0)
            if (delta > 0) {
                for (i in chordIndex + 1 until offsets.size) offsets[i] = maxOf(offsets[i], offsets[i - 1] + 1)
            } else {
                for (i in chordIndex - 1 downTo 0) offsets[i] = minOf(offsets[i], offsets[i + 1] - 1)
            }
            if (offsets.any { o -> o < 0 }) it
            else it.copy(chords = it.chords.mapIndexed { i, c -> c.copy(offset = offsets[i]) }.sortedBy { c -> c.offset })
        }
    }

    /**
     * Move a chord to [to], on the same line or another one, as when it's dragged there. A chord already at that
     * column, and any in the way of that one, are pushed right. Nothing moves if [to] isn't on a line of text.
     */
    fun moveChordTo(line: Int, chordIndex: Int, to: DocPosition): EditorContent {
        val chord = (lines.getOrNull(line)?.line as? ChordLine)?.chords?.getOrNull(chordIndex) ?: return this
        if (lines.getOrNull(to.line)?.line !is ChordLine) return this
        val column = to.column.coerceAtLeast(0)
        if (to.line == line && column == chord.offset) return this
        return removeChord(line, chordIndex).updateChordLine(to.line) {
            val (before, after) = it.chords.partition { c -> c.offset < column }
            var free = column + 1
            it.copy(chords = before + chord.copy(offset = column) + after.map { c ->
                c.copy(offset = maxOf(c.offset, free)).also { pushed -> free = pushed.offset + 1 }
            })
        }
    }

    fun removeChord(line: Int, chordIndex: Int): EditorContent = updateChordLine(line) {
        if (chordIndex !in it.chords.indices) it else it.copy(chords = it.chords.filterIndexed { i, _ -> i != chordIndex })
    }

    /**
     * Put a section heading such as `[Chorus]` at [line]: on it if it's empty, otherwise on a new line below it.
     * An empty line follows the heading to write the section in. Returns the new content and the position of that
     * empty line.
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
            (line + 1).coerceAtMost(lines.size).also { newLines.add(it, header) }
        }
        newLines.add(headerAt + 1, empty)
        return EditorContent(newLines) to DocPosition(headerAt + 1, 0)
    }

    /**
     * Insert [staff] lines of tablature below [line]. Returns the new content and the position at the start of the
     * staff's first line.
     */
    fun insertStaff(line: Int, staff: List<String>): Pair<EditorContent, DocPosition> {
        val at = (line + 1).coerceIn(0, lines.size)
        val origin = lines.getOrNull(line)?.origin?.takeIf { it.inTab } ?: LineOrigin(nextBlockId(), inTab = true)
        val newLines = lines.toMutableList().apply { addAll(at, staff.map { DocLine(RawLine(it), origin) }) }
        return EditorContent(newLines) to DocPosition(at, 0)
    }

    /**
     * Replace the text of the lines from [start] with [texts], one for one, as tablature (raw lines). Each line
     * keeps its block.
     */
    fun replaceLines(start: Int, texts: List<String>): EditorContent {
        val newLines = lines.toMutableList()
        texts.forEachIndexed { i, text ->
            val index = start + i
            if (index in newLines.indices) newLines[index] = newLines[index].copy(line = RawLine(text))
        }
        return EditorContent(newLines)
    }

    /**
     * Remove the lines from [start] up to [end]
     */
    fun removeLines(start: Int, end: Int): EditorContent {
        if (start !in 0..end || end > lines.size) return this
        return EditorContent(lines.subList(0, start) + lines.subList(end, lines.size))
    }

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

    private fun updateChordLine(line: Int, transform: (ChordLine) -> ChordLine): EditorContent {
        val docLine = lines.getOrNull(line) ?: return this
        val chordLine = docLine.line as? ChordLine ?: return this
        return EditorContent(lines.toMutableList().apply { set(line, docLine.copy(line = transform(chordLine))) })
    }

    /** The block typed text joins at [line]: that line's, or a new `[tab]` block */
    private fun textOrigin(line: Int): LineOrigin = lines.getOrNull(line)?.origin ?: neighbourOrigin(line)

    /** For lines added at [index] with nothing to replace: the block of the line before, or a new `[tab]` block */
    private fun neighbourOrigin(index: Int): LineOrigin =
        lines.getOrNull(index - 1)?.origin?.takeIf { it.inTab } ?: LineOrigin(nextBlockId(), inTab = true)

    private fun nextBlockId(): Int = (lines.maxOfOrNull { it.origin.block } ?: -1) + 1

    /**
     * After an edit, a line that now looks like tablature becomes a raw line (in a `[tab]` block, so the tab screen
     * keeps it aligned), and a raw line that no longer does is read for chords again
     */
    private fun reclassify(docLine: DocLine): DocLine {
        val line = docLine.line
        return when {
            line is ChordLine && TabMarkup.isTablatureLine(line.text) -> {
                val origin = if (docLine.origin.inTab) docLine.origin else LineOrigin(nextBlockId(), inTab = true)
                DocLine(RawLine(TabMarkup.serializeLine(line)), origin)
            }
            line is RawLine && !TabMarkup.isTablatureLine(line.text) -> docLine.copy(line = TabMarkup.parseLine(line.text))
            else -> docLine
        }
    }

    companion object {
        fun fromDocument(document: TabDocument): EditorContent = EditorContent(
            document.blocks.flatMapIndexed { index, block -> block.lines.map { DocLine(it, LineOrigin(index, block.inTab)) } }
        )

        fun fromMarkup(content: String): EditorContent = fromDocument(TabMarkup.parse(content))

        /**
         * A line counts as a staff line if it's tablature; empty lines between staff lines (the gap between two
         * staves) belong to the staff too. A text section follows a staff at the end of the document, so there's
         * always somewhere to type after it.
         */
        private fun buildSections(lines: List<DocLine>): List<EditorSection> {
            fun isStaff(i: Int) = lines[i].line.let { it is RawLine && TabMarkup.isTablatureLine(it.text) }
            val staff = BooleanArray(lines.size) { isStaff(it) }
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
         * Replace [old] lines with the lines of [newText], moving each chord with the character it's above.
         *
         * The edit is located by the common prefix and suffix of the old and new text:
         * - lines before and after it keep their chords
         * - on the line where it starts, chords before it stay; if it starts at the end of the line, chords at or
         *   past the end stay too, so typing there puts the new text under them
         * - on the line where it ends, chords after it move with the text that follows
         * - chords inside the replaced text are dropped if it spanned a line break, or otherwise move to its start
         *
         * New lines join the block of the line the edit started on, or [newOrigin] if there were no lines.
         */
        internal fun editLines(old: List<DocLine>, newText: String, newOrigin: LineOrigin): List<DocLine> {
            val oldText = old.joinToString("\n") { it.line.text }
            if (oldText == newText && old.isNotEmpty()) return old
            val newTexts = newText.split('\n')
            if (old.isEmpty()) return newTexts.map { DocLine(ChordLine(it), newOrigin) }

            val (prefix, suffix) = commonAffix(oldText, newText)
            val oldEnd = oldText.length - suffix
            val newEnd = newText.length - suffix

            val start = positionIn(oldText, 0, prefix)
            val oldStop = positionIn(oldText, 0, oldEnd)
            val newStop = positionIn(newText, 0, newEnd)
            val first = start.line
            val replacedSpansLines = oldText.substring(prefix, oldEnd).contains('\n')
            val startsAtLineEnd = start.column == old[first].line.text.length

            val chordsByLine = List(newStop.line - first + 1) { mutableListOf<PlacedChord>() }
            fun chordsOf(i: Int) = (old[i].line as? ChordLine)?.chords.orEmpty()

            if (first == oldStop.line && first == newStop.line) {
                // the edit is within one line
                chordsByLine[0] += shiftChords(old[first].line.text, newTexts[first], chordsOf(first))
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

            val origin = old[first].origin
            val middle = (first..newStop.line).map { i ->
                val previous = old.getOrNull(i)?.line?.takeIf { i <= oldStop.line }
                val chords = chordsByLine[i - first].sortedBy { it.offset }
                // raw lines (tablature) stay raw; whether they still are tablature is decided afterwards
                val line = if (previous is RawLine && chords.isEmpty()) RawLine(newTexts[i]) else ChordLine(newTexts[i], chords)
                DocLine(line, origin)
            }
            return old.subList(0, first) + middle + old.subList(oldStop.line + 1, old.size)
        }
    }
}

