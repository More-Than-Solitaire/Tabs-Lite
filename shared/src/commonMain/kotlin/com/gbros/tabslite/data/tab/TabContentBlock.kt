package com.gbros.tabslite.data.tab

/** One block of a tab's content to show */
data class TabContentBlock(
    /** The block's text, with its chords and links */
    val content: TabText,

    /** Whether the content was in a `[tab]` block */
    val tab: Boolean,

    /**
     * A `[tab]` block with more than one line must keep its character alignment; a single `[tab]` line
     * is a lyric line with its chords attached to characters, so it needs no alignment.
     */
    val monospace: Boolean = false,

    /** Whether a blank line came before this block, so it's shown with a gap above it */
    val spaceBefore: Boolean = false,

    /** Whether it's only text, close under the block before it (unless [spaceBefore]) and with no room above its lines for chords */
    val compact: Boolean = false,
)
