package com.gbros.tabslite.data.tab.editor

/**
 * Converts between stored tab markup and [TabDocument].
 *
 * Markup format (as read by [com.gbros.tabslite.viewmodel.TabContent]):
 * - `{ch:NAME}` marks a chord. Inside a `[tab]...[/tab]` block it is drawn above the character that follows it;
 *   outside one it is drawn inline.
 * - Text between blocks is trimmed before rendering, as is the text inside each `[tab]` block.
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

    /**
     * Lines that look like guitar tablature, e.g. `e|-----0---|` or `|--3--5--|`.
     */
    private val TABLATURE = Regex("\\|.*-{2,}|-{2,}.*\\|")

    fun parse(content: String): TabDocument {
        val normalized = content.replace("\r\n", "\n").replace('\r', '\n')
        val blocks = mutableListOf<EditorBlock>()

        fun addSegment(segment: String, inTab: Boolean) {
            val trimmed = segment.trim()
            if (trimmed.isNotEmpty()) {
                blocks.add(EditorBlock(inTab, trimmed.split('\n').map { parseLine(it) }))
            }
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
     * which lyrics don't need.
     */
    fun serialize(document: TabDocument): String {
        return document.blocks
            .filter { block -> block.lines.any { !it.isBlank() } }
            .flatMap { block ->
                if (block.inTab) {
                    groupTabLines(block.lines).map { group -> TAB_START + group.joinToString("\n") { serializeLine(it) } + TAB_END }
                } else {
                    listOf(block.lines.joinToString("\n") { serializeLine(it) })
                }
            }
            .joinToString("\n")
    }

    /**
     * Split the lines of a `[tab]` block into the groups that get their own wrapper:
     * - each lyric line on its own
     * - a line of only chords together with the lyric line right below it, since chords positioned with spaces only
     *   line up with the lyrics in a monospace font
     * - each run of raw lines together, including blank lines between them (the gap between two staves)
     *
     * Other blank lines are dropped, since blank space between `[tab]` blocks isn't shown.
     */
    private fun groupTabLines(lines: List<EditorLine>): List<List<EditorLine>> {
        val groups = mutableListOf<MutableList<EditorLine>>()
        var rawRun: MutableList<EditorLine>? = null
        var chordsOnlyGroup: MutableList<EditorLine>? = null
        lines.forEachIndexed { index, line ->
            val pendingChordsOnly = chordsOnlyGroup
            chordsOnlyGroup = null
            when {
                line.isBlank() -> {
                    val nextLine = lines.subList(index + 1, lines.size).firstOrNull { !it.isBlank() }
                    if (rawRun != null && nextLine is RawLine) rawRun.add(line) else rawRun = null
                }
                line is RawLine -> {
                    val run = rawRun ?: mutableListOf<EditorLine>().also { groups.add(it) }
                    run.add(line)
                    rawRun = run
                }
                pendingChordsOnly != null && !line.isChordsOnly() -> {
                    rawRun = null
                    pendingChordsOnly.add(line)
                }
                else -> {
                    rawRun = null
                    val group = mutableListOf(line)
                    groups.add(group)
                    if (line.isChordsOnly()) chordsOnlyGroup = group
                }
            }
        }
        return groups
    }

    private fun EditorLine.isChordsOnly(): Boolean = this is ChordLine && text.isBlank() && chords.isNotEmpty()

    internal fun parseLine(line: String): EditorLine {
        if (TABLATURE.containsMatchIn(line) || hasUnclosedChordTag(line)) {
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
}
