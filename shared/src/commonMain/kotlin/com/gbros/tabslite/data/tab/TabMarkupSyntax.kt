package com.gbros.tabslite.data.tab

/**
 * `{ch:NAME}` marks a chord: inside a `[tab]...[/tab]` block it's drawn above the character that
 * follows it, outside one it's drawn inline. A line that is only `[Name]` is a section header.
 */
internal object TabMarkupSyntax {
    /** Starts a `[tab]` block */
    const val TAB_START = "[tab]"
    /** Ends a `[tab]` block */
    const val TAB_END = "[/tab]"
    /** What a chord tag starts with */
    const val CHORD_START = "{ch:"

    /** A chord tag; group 1 is the chord's name */
    val CHORD_TAG = Regex("\\{ch:([^}]*)\\}")

    /** A `[tab]` block; group 1 is what's inside it */
    val TAB_BLOCK = Regex("\\[tab]([\\s\\S]*?)\\[/tab]")

    /** Two line breaks with only whitespace between them */
    private val BLANK_LINE = Regex("\\n[ \\t\\r]*\\n")

    /** A line that's only a name in square brackets; group 1 is the name */
    private val SECTION_HEADER = Regex("^\\s*\\[([^\\[\\]]+)]\\s*$")

    /** The tag that marks chord [name] */
    fun chordTag(name: String): String = "$CHORD_START$name}"

    /** What's between the brackets if [line] is a section header such as `[Chorus]`, otherwise null */
    fun sectionName(line: String): String? = SECTION_HEADER.matchEntire(line)?.groupValues?.get(1)

    /**
     * [text] is never empty, without blank lines or spaces around it, except the spaces its first line
     * starts with if it's a `[tab]` block of several lines.
     */
    class Segment(val text: String, val inTab: Boolean, val blankLineBefore: Boolean)

    /**
     * [blankLinesInsideTabBlocksCount]: whether a blank line at the start or end of a `[tab]` block counts
     * as one between segments. The editor keeps them, so saving a tab writes the same markup it always has.
     */
    fun segments(content: String, blankLinesInsideTabBlocksCount: Boolean = false): List<Segment> {
        val segments = mutableListOf<Segment>()
        var blankLineBefore = false

        fun add(raw: String, inTab: Boolean) {
            val text = if (inTab) trimTabBlock(raw) else raw.trim()
            if (text.isEmpty()) {
                blankLineBefore = blankLineBefore || hasBlankLine(raw)
                return
            }
            val edgesCount = !inTab || blankLinesInsideTabBlocksCount
            if (edgesCount) blankLineBefore = blankLineBefore || hasBlankLine(raw.takeWhile { it.isWhitespace() })
            segments.add(Segment(text, inTab, blankLineBefore && segments.isNotEmpty()))
            blankLineBefore = edgesCount && hasBlankLine(raw.takeLastWhile { it.isWhitespace() })
        }

        var lastIndex = 0
        TAB_BLOCK.findAll(content).forEach { match ->
            add(content.substring(lastIndex, match.range.first), inTab = false)
            add(match.groupValues[1], inTab = true)
            lastIndex = match.range.last + 1
        }
        add(content.substring(lastIndex), inTab = false)
        return segments
    }

    /** Several lines are kept lined up with each other, so the first then keeps the spaces it starts with. */
    private fun trimTabBlock(raw: String): String {
        val text = raw.trim()
        if ('\n' !in text) return text
        val firstLine = raw.lastIndexOf('\n', startIndex = raw.indexOfFirst { !it.isWhitespace() }) + 1
        return raw.substring(firstLine).trimEnd()
    }

    /** Whether [whitespace] has a blank line in it */
    private fun hasBlankLine(whitespace: String): Boolean = BLANK_LINE.containsMatchIn(whitespace)
}
