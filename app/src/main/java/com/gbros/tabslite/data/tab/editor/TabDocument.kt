package com.gbros.tabslite.data.tab.editor

/**
 * Structured representation of tab content markup, used by the visual tab editor.
 *
 * The document mirrors the block structure that [com.gbros.tabslite.viewmodel.TabContent] renders: content is split
 * into blocks that are either inside a `[tab]...[/tab]` wrapper (chords drawn above the following character) or
 * outside one (chords drawn inline). Each block holds one or more lines.
 *
 * Use [TabMarkup.parse] and [TabMarkup.serialize] to convert to and from the stored markup string.
 */
data class TabDocument(val blocks: List<EditorBlock>) {
    /**
     * Every line in the document in display order, with its address.
     */
    val lines: List<LineRef>
        get() = blocks.flatMapIndexed { blockIndex, block ->
            block.lines.mapIndexed { lineIndex, line -> LineRef(LineAddress(blockIndex, lineIndex), line, block.inTab) }
        }

    /**
     * The distinct chord names used anywhere in the document, in order of first appearance.
     */
    val usedChords: List<String>
        get() = blocks.flatMap { b -> b.lines.filterIsInstance<ChordLine>().flatMap { l -> l.chords.map { it.name } } }.distinct()

    companion object {
        /**
         * A document with a single empty line, ready for the user to start typing.
         */
        fun empty(): TabDocument = TabDocument(listOf(EditorBlock(inTab = true, lines = listOf(ChordLine("")))))
    }
}

/**
 * A run of lines that are either all inside a `[tab]` wrapper or all outside one.
 */
data class EditorBlock(val inTab: Boolean, val lines: List<EditorLine>)

sealed interface EditorLine {
    /**
     * The visible text of the line, without chord markup.
     */
    val text: String
}

/**
 * A line of lyrics (or any text) with chords placed above specific characters.
 *
 * @param chords Chords, sorted by [PlacedChord.offset]. Chords sharing an offset keep their relative order.
 */
data class ChordLine(override val text: String, val chords: List<PlacedChord> = emptyList()) : EditorLine {
    /**
     * Whether this line looks like a section header such as `[Chorus]`.
     */
    val isSectionHeader: Boolean get() = chords.isEmpty() && SECTION_HEADER.matches(text.trim())

    private companion object {
        val SECTION_HEADER = Regex("\\[[^\\[\\]]+]")
    }
}

/**
 * A line kept verbatim as markup, e.g. tablature (`e|--0--|`) or a line with a malformed chord tag. The visual
 * editor edits it as plain monospace text.
 */
data class RawLine(override val text: String) : EditorLine

/**
 * A chord drawn above the character at [offset] in a [ChordLine]'s text. An offset at or beyond the end of the text
 * places the chord after the last character.
 */
data class PlacedChord(val offset: Int, val name: String)

data class LineAddress(val block: Int, val line: Int)

data class LineRef(val address: LineAddress, val line: EditorLine, val inTab: Boolean)

/**
 * Which editor the create-tab Content page shows: the visual (chords above lyrics) editor or the raw markup editor.
 */
enum class EditorMode { Visual, Markup }
