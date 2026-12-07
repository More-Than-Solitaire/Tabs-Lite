package com.gbros.tabslite.data.tab

import androidx.compose.ui.text.AnnotatedString

/**
 * Represents one line of chord content in a tab (or a block of non-chord text)
 */
data class TabContentBlock(
    /**
     * The textual content of the tab, along with chord or URL annotations
     */
    val content: AnnotatedString,

    /**
     * Whether the content was in a `[tab]` block. Informs content styling. If true, content will be double-spaced and chords will be raised above
     * the text content. This will usually be true for most tab content lines, false for introductory text and chord-only interludes.
     */
    val tab: Boolean,

    /**
     * Whether the content must keep its character alignment: a `[tab]` block with more than one line, such as tablature (`e|---12-10---|`)
     * or a chord fingering chart. A single `[tab]` line is a lyric line with its chords attached to characters, so it needs no alignment.
     * Monospace blocks are always shown in a monospace font, not wrapped, and scaled down to fit the screen width.
     */
    val monospace: Boolean = false,

    /**
     * Whether a blank line came before this block, so it starts a new paragraph (usually a verse in a song that has no
     * `[Verse]` headings) and is shown with a gap above it.
     */
    val spaceBefore: Boolean = false
)
