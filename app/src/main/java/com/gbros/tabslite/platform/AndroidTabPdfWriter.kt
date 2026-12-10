package com.gbros.tabslite.platform

import com.gbros.tabslite.ui.tab.TabPdfWriter
import com.gbros.tabslite.ui.tab.writeTabPdf
import com.gbros.tabslite.data.chord.ChordNotation
import java.io.ByteArrayOutputStream

/**
 * [TabPdfWriter] with Android's PdfDocument (see [writeTabPdf])
 */
object AndroidTabPdfWriter : TabPdfWriter {
    override fun write(title: String, transposedContent: String, notation: ChordNotation): ByteArray =
        ByteArrayOutputStream().also { writeTabPdf(title, transposedContent, it, notation) }.toByteArray()
}
