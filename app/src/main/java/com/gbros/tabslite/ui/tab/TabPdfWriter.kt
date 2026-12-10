package com.gbros.tabslite.ui.tab

import com.gbros.tabslite.data.chord.ChordNotation

/**
 * Lays a tab out as a PDF file
 */
fun interface TabPdfWriter {
    /**
     * The PDF of a tab: [title] at the top, then its lines with each chord above the character it
     * belongs to
     *
     * @param transposedContent the tab's content (with `{ch:...}` chord tags), already transposed
     * @param notation how chord names are written
     */
    fun write(title: String, transposedContent: String, notation: ChordNotation): ByteArray
}
