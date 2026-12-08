package com.gbros.tabslite.data.tab.editor

/**
 * Converts between stored tab markup and [TabDocument].
 *
 * Markup format (as read by [com.gbros.tabslite.data.tab.TabContent]):
 * - `{ch:NAME}` marks a chord. Inside a `[tab]...[/tab]` block it is drawn above the character that follows it;
 *   outside one it is drawn inline.
 * - Text between blocks is trimmed before rendering, as is the text inside each `[tab]` block. A blank line between
 *   two blocks is shown as a gap, which the editor keeps as an empty line.
 *
 * [serialize] of a parsed document shows the same lines, text and chords as the original content (line endings are
 * normalized to `\n`), though lyric lines that shared a `[tab]` block each get their own; see [serialize].
 */
object TabMarkup {
    private const val CHORD_START = "{ch:"
    private const val CHORD_END = "}"
    private const val TAB_START = "[tab]"
    private const val TAB_END = "[/tab]"

    private val TAB_BLOCK = Regex("\\[tab](.*?)\\[/tab]", RegexOption.DOT_MATCHES_ALL)

    /** Two line breaks with only spaces between them (content is normalized to `\n` before this is used). */
    private val BLANK_LINE = Regex("\\n[ \\t]*\\n")

    /**
     * Lines that look like guitar tablature, e.g. `e|-----0---|` or `|--3--5--|`.
     */
    private val TABLATURE = Regex("\\|.*-{2,}|-{2,}.*\\|")

    /**
     * Whether [line] looks like guitar tablature. Such lines are kept as they are and written in a `[tab]` block
     * with the lines around them, which the tab screen shows in a monospace font so they stay aligned.
     */
    fun isTablatureLine(line: String): Boolean = TABLATURE.containsMatchIn(line)

    fun parse(content: String): TabDocument {
        val normalized = content.replace("\r\n", "\n").replace('\r', '\n')
        val blocks = mutableListOf<EditorBlock>()
        // a blank line between two blocks starts a new paragraph (a verse, in songs without [Verse] headings); it's
        // kept as an empty line at the start of the next block
        var blankLineBefore = false

        fun addSegment(segment: String, inTab: Boolean) {
            val trimmed = segment.trim()
            if (trimmed.isEmpty()) {
                blankLineBefore = blankLineBefore || hasBlankLine(segment)
                return
            }
            blankLineBefore = blankLineBefore || hasBlankLine(segment.takeWhile { it.isWhitespace() })
            val lines = trimmed.split('\n').map { parseLine(it) }
            blocks.add(EditorBlock(inTab, if (blankLineBefore && blocks.isNotEmpty()) listOf(ChordLine("")) + lines else lines))
            blankLineBefore = hasBlankLine(segment.takeLastWhile { it.isWhitespace() })
        }

        var lastIndex = 0
        TAB_BLOCK.findAll(normalized).forEach { match ->
            addSegment(normalized.substring(lastIndex, match.range.first), inTab = false)
            addSegment(match.groupValues[1], inTab = true)
            lastIndex = match.range.last + 1
        }
        addSegment(normalized.substring(lastIndex), inTab = false)

        return if (blocks.isEmpty()) TabDocument.empty() else TabDocument(blocks)
    }

    /**
     * Convert a document to markup. Inside `[tab]` each lyric line gets its own wrapper, while consecutive raw lines
     * (tablature) share one: the tab screen shows a multi-line `[tab]` block in a monospace font to keep it aligned,
     * which lyrics don't need. Blank lines between them are kept as one blank line between the blocks, which the tab
     * screen shows as a gap (see [com.gbros.tabslite.data.tab.TabContentBlock.spaceBefore]).
     */
    fun serialize(document: TabDocument): String {
        val pieces = mutableListOf<String>()
        var blankLineBefore = false

        fun emit(piece: String, blankBefore: Boolean) {
            // no gap before the first piece: the tab screen doesn't show one there
            if ((blankLineBefore || blankBefore) && pieces.isNotEmpty()) pieces.add("")
            pieces.add(piece)
            blankLineBefore = false
        }

        document.blocks.forEach { block ->
            if (block.inTab) {
                val (groups, blankAfter) = groupTabLines(block.lines)
                groups.forEach { group -> emit(TAB_START + group.lines.joinToString("\n") { serializeLine(it) } + TAB_END, group.blankBefore) }
                blankLineBefore = blankLineBefore || blankAfter
            } else {
                // the tab screen trims the text between blocks, so blank lines at either end only matter as a gap
                val first = block.lines.indexOfFirst { !it.isBlank() }
                if (first == -1) {
                    blankLineBefore = true
                    return@forEach
                }
                val last = block.lines.indexOfLast { !it.isBlank() }
                emit(block.lines.subList(first, last + 1).joinToString("\n") { serializeLine(it) }, blankBefore = first > 0)
                blankLineBefore = last < block.lines.lastIndex
            }
        }
        return pieces.joinToString("\n")
    }

    /** Lines that get one `[tab]` wrapper, and whether a blank line comes before them. */
    private class TabLineGroup(val blankBefore: Boolean) {
        val lines = mutableListOf<EditorLine>()
    }

    /**
     * Split the lines of a `[tab]` block into the groups that get their own wrapper:
     * - each lyric line on its own
     * - a line of only chords together with the lyric line right below it, since chords positioned with spaces only
     *   line up with the lyrics in a monospace font
     * - each run of raw lines together, including blank lines between them (the gap between two staves)
     *
     * Other blank lines become a gap before the next group; the returned flag says whether blank lines are left over
     * after the last group.
     */
    private fun groupTabLines(lines: List<EditorLine>): Pair<List<TabLineGroup>, Boolean> {
        val groups = mutableListOf<TabLineGroup>()
        var rawRun: TabLineGroup? = null
        var chordsOnlyGroup: TabLineGroup? = null
        var blankLineBefore = false

        fun newGroup(line: EditorLine): TabLineGroup {
            val group = TabLineGroup(blankLineBefore).also { it.lines.add(line) }
            groups.add(group)
            blankLineBefore = false
            return group
        }

        lines.forEachIndexed { index, line ->
            val pendingChordsOnly = chordsOnlyGroup
            chordsOnlyGroup = null
            when {
                line.isBlank() -> {
                    val nextLine = lines.subList(index + 1, lines.size).firstOrNull { !it.isBlank() }
                    val run = rawRun
                    if (run != null && nextLine is RawLine) {
                        run.lines.add(line)
                    } else {
                        rawRun = null
                        blankLineBefore = true
                    }
                }
                line is RawLine -> {
                    val run = rawRun
                    if (run != null) run.lines.add(line) else rawRun = newGroup(line)
                }
                pendingChordsOnly != null && !line.isChordsOnly() -> {
                    rawRun = null
                    pendingChordsOnly.lines.add(line)
                }
                else -> {
                    rawRun = null
                    val group = newGroup(line)
                    if (line.isChordsOnly()) chordsOnlyGroup = group
                }
            }
        }
        return groups to blankLineBefore
    }

    private fun EditorLine.isChordsOnly(): Boolean = this is ChordLine && text.isBlank() && chords.isNotEmpty()

    internal fun parseLine(line: String): EditorLine {
        if (isTablatureLine(line) || hasUnclosedChordTag(line)) {
            return RawLine(line)
        }

        val text = StringBuilder()
        val chords = mutableListOf<PlacedChord>()
        var index = 0
        while (true) {
            val start = line.indexOf(CHORD_START, index)
            if (start == -1) break
            val end = line.indexOf(CHORD_END, start + CHORD_START.length)
            text.append(line, index, start)
            chords.add(PlacedChord(text.length, line.substring(start + CHORD_START.length, end)))
            index = end + CHORD_END.length
        }
        text.append(line.substring(index))

        return ChordLine(text.toString(), chords)
    }

    internal fun serializeLine(line: EditorLine): String {
        return when (line) {
            is RawLine -> line.text
            is ChordLine -> {
                val maxOffset = line.chords.maxOfOrNull { it.offset } ?: 0
                val result = StringBuilder(line.text.padEnd(maxOffset))
                // insert from the right so earlier offsets stay valid; reversed so same-offset chords keep their order
                line.chords.sortedBy { it.offset }.asReversed().forEach { chord ->
                    result.insert(chord.offset, CHORD_START + chord.name + CHORD_END)
                }
                result.toString()
            }
        }
    }

    private fun hasUnclosedChordTag(line: String): Boolean {
        var index = 0
        while (true) {
            val start = line.indexOf(CHORD_START, index)
            if (start == -1) return false
            val end = line.indexOf(CHORD_END, start + CHORD_START.length)
            if (end == -1) return true
            index = end + CHORD_END.length
        }
    }

    private fun EditorLine.isBlank(): Boolean = text.isBlank() && (this !is ChordLine || chords.isEmpty())

    /** Whether [whitespace] holds an empty line, that is two line breaks with only spaces between them. */
    private fun hasBlankLine(whitespace: String): Boolean = BLANK_LINE.containsMatchIn(whitespace)
}
