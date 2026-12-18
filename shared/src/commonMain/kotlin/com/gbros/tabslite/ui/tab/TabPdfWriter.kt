package com.gbros.tabslite.ui.tab

import com.gbros.tabslite.data.chord.ChordNotation

fun interface TabPdfWriter {
    /** [transposedContent] is the tab's content (with `{ch:...}` chord tags), already transposed. */
    fun write(title: String, transposedContent: String, notation: ChordNotation): ByteArray
}
