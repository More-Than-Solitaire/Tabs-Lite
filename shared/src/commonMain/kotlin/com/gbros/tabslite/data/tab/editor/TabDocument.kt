package com.gbros.tabslite.data.tab.editor

import com.gbros.tabslite.data.tab.TabMarkupSyntax

data class TabDocument(val blocks: List<EditorBlock>) {
    companion object {
        fun empty(): TabDocument = TabDocument(listOf(EditorBlock(inTab = true, lines = listOf(ChordLine("")))))
    }
}

data class EditorBlock(val inTab: Boolean, val lines: List<EditorLine>)

sealed interface EditorLine {
    /** Without chord markup */
    val text: String

    val isBlank: Boolean get() = text.isBlank() && (this !is ChordLine || chords.isEmpty())
}

/** [chords] are sorted by [PlacedChord.offset]; chords sharing an offset keep their relative order. */
data class ChordLine(override val text: String, val chords: List<PlacedChord> = emptyList()) : EditorLine {
    /** Null unless this line is a section header such as `[Chorus]` */
    val sectionName: String? get() = if (chords.isEmpty()) TabMarkupSyntax.sectionName(text.trim())?.trim() else null

    val isSectionHeader: Boolean get() = sectionName != null
}

/** A line kept verbatim as markup, e.g. tablature (`e|--0--|`) or a line with a malformed chord tag */
data class RawLine(override val text: String) : EditorLine

/** An [offset] at or beyond the end of the text places the chord after the last character. */
data class PlacedChord(val offset: Int, val name: String)

enum class EditorMode { Visual, Markup }
