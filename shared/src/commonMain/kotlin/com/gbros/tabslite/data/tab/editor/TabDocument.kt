package com.gbros.tabslite.data.tab.editor

import com.gbros.tabslite.data.tab.TabMarkupSyntax

/**
 * Structured representation of tab content markup, used by the visual tab editor.
 *
 * The document mirrors the block structure that [com.gbros.tabslite.data.tab.TabContent] renders: content is split
 * into blocks that are either inside a `[tab]...[/tab]` wrapper (chords drawn above the following character) or
 * outside one (chords drawn inline). Each block holds one or more lines.
 *
 * Use [TabMarkup.parse] and [TabMarkup.serialize] to convert to and from the stored markup string, and
 * [EditorContent] to edit it.
 */
data class TabDocument(val blocks: List<EditorBlock>) {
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

    /**
     * Whether the line shows nothing: no text and no chords
     */
    val isBlank: Boolean get() = text.isBlank() && (this !is ChordLine || chords.isEmpty())
}

/**
 * A line of lyrics (or any text) with chords placed above specific characters.
 *
 * @param chords Chords, sorted by [PlacedChord.offset]. Chords sharing an offset keep their relative order.
 */
data class ChordLine(override val text: String, val chords: List<PlacedChord> = emptyList()) : EditorLine {
    /**
     * The section's name if this line is a section header such as `[Chorus]`, otherwise null
     */
    val sectionName: String? get() = if (chords.isEmpty()) TabMarkupSyntax.sectionName(text.trim())?.trim() else null

    val isSectionHeader: Boolean get() = sectionName != null
}

/**
 * A line kept verbatim as markup, e.g. tablature (`e|--0--|`) or a line with a malformed chord tag. The visual
 * editor shows tablature as a staff and other raw lines as plain text.
 */
data class RawLine(override val text: String) : EditorLine

/**
 * A chord drawn above the character at [offset] in a [ChordLine]'s text. An offset at or beyond the end of the text
 * places the chord after the last character.
 */
data class PlacedChord(val offset: Int, val name: String)

/**
 * Which editor the create-tab Content page shows: the visual (chords above lyrics) editor or the raw markup editor.
 */
enum class EditorMode { Visual, Markup }
