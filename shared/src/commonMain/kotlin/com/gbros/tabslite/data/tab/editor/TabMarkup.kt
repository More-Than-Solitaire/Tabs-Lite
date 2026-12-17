package com.gbros.tabslite.data.tab.editor

import com.gbros.tabslite.data.tab.TabMarkupSyntax
import com.gbros.tabslite.data.tab.TabMarkupSyntax.TAB_END
import com.gbros.tabslite.data.tab.TabMarkupSyntax.TAB_START

/**
 * Converts between stored tab markup ([TabMarkupSyntax]) and [TabDocument]. A blank line between two blocks, which
 * the tab screen shows as a gap, is an empty line in the document.
 *
 * [serialize] of a parsed document shows the same lines, text and chords as the original content (line endings are
 * normalized to `\n`), though lyric lines that shared a `[tab]` block each get their own; see [serialize].
 */
object TabMarkup {
    /**
     * Lines that look like guitar tablature, e.g. `e|-----0---|` or `|--3--5--|`.
     */
    private val TABLATURE = Regex("\\|.*-{2,}|-{2,}.*\\|")

    /**
     * Whether [line] looks like guitar tablature. Such lines are kept as they are and written in a `[tab]` block
     * with the lines around them, which the tab screen shows in a monospace font so they stay aligned.
     *
     * This is looser than what the staff editor can edit and transposing moves
     * ([com.gbros.tabslite.data.tab.TablatureTranspose.isStaffLine]), which need to tell the frets apart: a line
     * with words after its staff (`|--3--| play twice`) is still kept aligned here.
     */
    fun isTablatureLine(line: String): Boolean = TABLATURE.containsMatchIn(line)

    fun parse(content: String): TabDocument {
        val normalized = content.replace("\r\n", "\n").replace('\r', '\n')
        val blocks = TabMarkupSyntax.segments(normalized, blankLinesInsideTabBlocksCount = true).map { segment ->
            val lines = segment.text.split('\n').map { parseLine(it) }
            // the gap before a block is an empty line at its start
            EditorBlock(segment.inTab, if (segment.blankLineBefore) listOf(ChordLine("")) + lines else lines)
        }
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
                groups.forEach { group ->
                    val lines = group.lines.joinToString("\n") { serializeLine(it) }
                    // a line on its own is shown without its indent, as there's nothing to line it up with
                    emit(TAB_START + (if (group.lines.size == 1) lines.trimStart() else lines) + TAB_END, group.blankBefore)
                }
                blankLineBefore = blankLineBefore || blankAfter
            } else {
                // the tab screen trims the text between blocks, so blank lines at either end only matter as a gap
                val first = block.lines.indexOfFirst { !it.isBlank }
                if (first == -1) {
                    blankLineBefore = true
                    return@forEach
                }
                val last = block.lines.indexOfLast { !it.isBlank }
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
                line.isBlank -> {
                    val nextLine = lines.subList(index + 1, lines.size).firstOrNull { !it.isBlank }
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

    /**
     * A line of markup as a line of text with its chords; tablature and a line with a chord tag that's never
     * closed are kept as they are
     */
    internal fun parseLine(line: String): EditorLine {
        if (isTablatureLine(line)) return RawLine(line)

        val text = StringBuilder()
        val chords = mutableListOf<PlacedChord>()
        var index = 0
        for (tag in TabMarkupSyntax.CHORD_TAG.findAll(line)) {
            text.append(line, index, tag.range.first)
            chords.add(PlacedChord(text.length, tag.groupValues[1]))
            index = tag.range.last + 1
        }
        val rest = line.substring(index)
        if (TabMarkupSyntax.CHORD_START in rest) return RawLine(line)

        return ChordLine(text.append(rest).toString(), chords)
    }

    /**
     * [line] as markup
     *
     * @param chordTag how a chord of that name is written
     */
    internal fun serializeLine(line: EditorLine, chordTag: (String) -> String = TabMarkupSyntax::chordTag): String = when (line) {
        is RawLine -> line.text
        is ChordLine -> {
            val maxOffset = line.chords.maxOfOrNull { it.offset } ?: 0
            val result = StringBuilder(line.text.padEnd(maxOffset))
            // insert from the right so earlier offsets stay valid; reversed so same-offset chords keep their order
            line.chords.sortedBy { it.offset }.asReversed().forEach { chord ->
                result.insert(chord.offset, chordTag(chord.name))
            }
            result.toString()
        }
    }
}
