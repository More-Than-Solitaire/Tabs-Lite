package com.gbros.tabslite.data.tab.editor

import com.gbros.tabslite.data.tab.TabMarkupSyntax

/** Tab markup as blocks of lines, as the tab editor works with it ([TabMarkup] converts to and from markup) */
data class TabDocument(val blocks: List<EditorBlock>) {
    companion object {
        /** A document with one empty line, in a `[tab]` block */
        fun empty(): TabDocument = TabDocument(listOf(EditorBlock(inTab = true, lines = listOf(ChordLine("")))))
    }
}

/** A run of lines that are either all inside a `[tab]` wrapper or all outside one */
data class EditorBlock(val inTab: Boolean, val lines: List<EditorLine>)

/** One line of a [TabDocument] */
sealed interface EditorLine {
    /** Without chord markup */
    val text: String

    /** Whether the line shows nothing: blank text and no chords */
    val isBlank: Boolean get() = text.isBlank() && (this !is ChordLine || chords.isEmpty())
}

/** [chords] are sorted by [PlacedChord.offset]; chords sharing an offset keep their relative order. */
data class ChordLine(override val text: String, val chords: List<PlacedChord> = emptyList()) : EditorLine {
    /** Null unless this line is a section header such as `[Chorus]` */
    val sectionName: String? get() = if (chords.isEmpty()) TabMarkupSyntax.sectionName(text.trim())?.trim() else null

    /** Whether this line is a section header such as `[Chorus]` */
    val isSectionHeader: Boolean get() = sectionName != null
}

/** A line kept verbatim as markup, e.g. tablature (`e|--0--|`) or a line with a malformed chord tag */
data class RawLine(override val text: String) : EditorLine

/** An [offset] at or beyond the end of the text places the chord after the last character. */
data class PlacedChord(val offset: Int, val name: String)

/** Which editor the create tab screen shows: the visual one or the markup itself */
enum class EditorMode { Visual, Markup }
