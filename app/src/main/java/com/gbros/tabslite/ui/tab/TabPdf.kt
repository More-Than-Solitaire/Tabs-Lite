package com.gbros.tabslite.ui.tab

import android.graphics.Paint
import android.graphics.Typeface
import android.graphics.pdf.PdfDocument
import com.gbros.tabslite.data.chord.ChordNotation
import com.gbros.tabslite.data.tab.ChordSpan
import com.gbros.tabslite.data.tab.TabContent
import com.gbros.tabslite.data.tab.TabContentBlock
import com.gbros.tabslite.data.tab.TabText
import java.io.OutputStream

/** The font size of the tab's text and chords, in points */
private const val CONTENT_FONT_SIZE = 12f

/**
 * Write a tab to [out] as an A4 PDF: [title] centered at the top, then the tab's lines with each
 * chord drawn above the character it belongs to. Blocks that must keep their columns (tablature,
 * chord charts; see [TabContentBlock.monospace]) are drawn in a monospace font, shrunk to fit the
 * page width, as the tab screen shows them.
 *
 * @param transposedContent the tab's content (with `{ch:...}` chord tags), already transposed
 * @param notation how chord names are written
 */
fun writeTabPdf(title: String, transposedContent: String, out: OutputStream, notation: ChordNotation = ChordNotation.English) {
    val doc = PdfDocument()
    try {
        drawTab(doc, title, transposedContent, notation)
        doc.writeTo(out)
        out.flush()
    } finally {
        doc.close()
    }
}

/**
 * One line of a block for the PDF: its text without the line break, and its chords, with offsets
 * from the start of the line.
 */
internal data class PdfLine(val text: String, val chords: List<ChordSpan>)

/**
 * Split this block's text into lines, each with its chords. A chord at the end of a line in a
 * `[tab]` block is attached to the line break after it, so it belongs to that line (as on the tab
 * screen and in [com.gbros.tabslite.data.chord.ChordSequence]), at the offset just past its text.
 */
internal fun TabText.pdfLines(): List<PdfLine> {
    val lines = mutableListOf<PdfLine>()
    var lineStart = 0
    while (true) {
        val newline = text.indexOf('\n', lineStart)
        val lineEnd = if (newline < 0) text.length else newline
        val lineChords = chords
            .filter { it.start in lineStart..lineEnd }
            .map { it.copy(start = it.start - lineStart, end = minOf(it.end, lineEnd) - lineStart) }
        lines.add(PdfLine(text.substring(lineStart, lineEnd).trimEnd('\r'), lineChords))
        if (newline < 0) break
        lineStart = newline + 1
    }
    return lines
}

/**
 * How many character columns a monospace block needs: its longest line, or the furthest a chord
 * name above it reaches, whichever is wider.
 */
internal fun monospaceColumns(lines: List<PdfLine>, notation: ChordNotation): Int = lines.maxOfOrNull { line ->
    maxOf(line.text.trimEnd().length, line.chords.maxOfOrNull { it.start + notation.display(it.chord).length } ?: 0)
} ?: 0

/**
 * The font size for a monospace block [columns] characters wide, whose characters are
 * [charWidthPerPoint] wide for each point of font size: [maxFontSize], or smaller if that's what it
 * takes to fit the block in [availableWidth], so its lines are never cut off.
 */
internal fun monospaceFontSize(columns: Int, charWidthPerPoint: Float, availableWidth: Float, maxFontSize: Float): Float {
    if (columns == 0 || charWidthPerPoint <= 0f) return maxFontSize
    val widthAtMax = columns * charWidthPerPoint * maxFontSize
    return if (widthAtMax <= availableWidth) maxFontSize else maxFontSize * availableWidth / widthAtMax
}

private fun drawTab(doc: PdfDocument, title: String, transposedContent: String, notation: ChordNotation) {
    val pageInfo = PdfDocument.PageInfo.Builder(595, 842, 1).create() // A4 page size

    // Margins
    val leftMargin = 40f
    val rightMargin = 40f
    val topMargin = 50f
    val bottomMargin = 50f
    val availableWidth = pageInfo.pageWidth - leftMargin - rightMargin

    var currentPageNumber = 1

    fun startNewPage(pageNumber: Int): PdfDocument.Page {
        val newPageInfo = PdfDocument.PageInfo.Builder(pageInfo.pageWidth, pageInfo.pageHeight, pageNumber).create()
        return doc.startPage(newPageInfo)
    }

    var page = startNewPage(currentPageNumber)
    var canvas = page.canvas

    // draw title
    val titlePaint = Paint().apply {
        typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
        textSize = 18f
        textAlign = Paint.Align.CENTER
        color = android.graphics.Color.BLACK // Explicitly set text color
    }
    val titleX = pageInfo.pageWidth / 2f // center the title on the page
    canvas.drawText(title, titleX, topMargin, titlePaint)

    // setup paints for content
    val contentPaint = Paint().apply {
        typeface = Typeface.create(Typeface.DEFAULT, Typeface.NORMAL)
        textSize = CONTENT_FONT_SIZE
        color = android.graphics.Color.BLACK
    }
    val chordTextPaint = Paint().apply {
        typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
        textSize = CONTENT_FONT_SIZE
        color = android.graphics.Color.BLACK
    }
    val monoPaint = Paint().apply {
        typeface = Typeface.MONOSPACE
        color = android.graphics.Color.BLACK
    }
    val monoChordPaint = Paint().apply {
        typeface = Typeface.create(Typeface.MONOSPACE, Typeface.BOLD)
        color = android.graphics.Color.BLACK
    }
    val monoCharWidthPerPoint = Paint(monoPaint).apply { textSize = 100f }.measureText("0") / 100f

    // the baseline of the last line drawn. The first line of content goes where it would after a line of chords and
    // lyrics, with some room after the title
    var currentY = topMargin + titlePaint.fontSpacing * 2 - contentPaint.fontSpacing * 2

    /** Move down [advance] to the next line's baseline, starting a new page if it doesn't fit */
    fun nextLine(advance: Float) {
        currentY += advance
        if (currentY > pageInfo.pageHeight - bottomMargin) {
            // Finish current page and start a new one
            doc.finishPage(page)
            page = startNewPage(++currentPageNumber)
            canvas = page.canvas
            currentY = topMargin
        }
    }

    TabContent(transposedContent, notation).contentBlocks.forEachIndexed { index, block ->
        // a block that starts a new paragraph has a blank line before it
        if (index > 0 && block.spaceBefore) currentY += contentPaint.fontSpacing * 2

        val lines = block.content.pdfLines()
        if (block.monospace) {
            val fontSize = monospaceFontSize(monospaceColumns(lines, notation), monoCharWidthPerPoint, availableWidth, CONTENT_FONT_SIZE)
            monoPaint.textSize = fontSize
            monoChordPaint.textSize = fontSize
            val charWidth = monoPaint.measureText("0")
            // single-spaced unless there are chords to fit between the lines
            val hasChords = block.content.chords.isNotEmpty()
            for (line in lines) {
                nextLine(if (hasChords) monoPaint.fontSpacing * 2 else monoPaint.fontSpacing)
                drawMonospaceLine(canvas, line, leftMargin, currentY, charWidth, monoPaint, monoChordPaint, notation)
            }
        } else {
            for (line in lines) {
                nextLine(contentPaint.fontSpacing * 2) // double spaced, with room for chords above the text
                drawLine(canvas, line, leftMargin, currentY, contentPaint, chordTextPaint, notation)
            }
        }
    }

    doc.finishPage(page)
}

/**
 * Draw a line of a monospace block with its baseline at [y]: the text as it is, so its columns line up with the
 * lines around it, and each chord above the column of the character it's attached to. A chord that would run into
 * the one before it is moved right, but the text never is.
 */
private fun drawMonospaceLine(
    canvas: android.graphics.Canvas,
    line: PdfLine,
    x: Float,
    y: Float,
    charWidth: Float,
    textPaint: Paint,
    chordPaint: Paint,
    notation: ChordNotation,
) {
    canvas.drawText(line.text, x, y, textPaint)
    var lastChordRightEdge = 0f
    for (chord in line.chords) {
        val chordText = notation.display(chord.chord)
        val chordX = maxOf(x + chord.start * charWidth, lastChordRightEdge)
        canvas.drawText(chordText, chordX, y - textPaint.textSize, chordPaint)
        lastChordRightEdge = chordX + chordPaint.measureText("$chordText ")
    }
}

/**
 * Draw a line of lyrics with its baseline at [y], each chord above the character it's attached to. A chord that
 * would run into the one before it is moved right, along with the rest of the line, so each chord stays above its
 * character.
 */
private fun drawLine(
    canvas: android.graphics.Canvas,
    line: PdfLine,
    x: Float,
    y: Float,
    contentPaint: Paint,
    chordTextPaint: Paint,
    notation: ChordNotation,
) {
    val text = line.text
    var currentX = x
    var lastCharIndexInLine = 0
    var lastChordRightEdge = 0f // right edge of the last chord drawn above this line, so chords don't overlap
    for (annotation in line.chords) {
        // a chord attached to the line break is at the end of the line, with no character under it
        val annotationStartInLine = annotation.start.coerceIn(lastCharIndexInLine, text.length)
        val annotationEndInLine = annotation.end.coerceIn(annotationStartInLine, text.length)

        // Draw text before this annotation
        if (annotationStartInLine > lastCharIndexInLine) {
            val textBefore = text.substring(lastCharIndexInLine, annotationStartInLine)
            canvas.drawText(textBefore, currentX, y, contentPaint)
            currentX += contentPaint.measureText(textBefore)
        }

        // The character in the main text that the chord is attached to
        val annotatedChar = text.substring(annotationStartInLine, annotationEndInLine)
        val chordText = notation.display(annotation.chord)

        if (!annotation.inline) {
            // Push a chord right if it would overlap the previous one, and move the rest of the lyrics with it
            // so the chord stays above the character it belongs to
            currentX = maxOf(currentX, lastChordRightEdge)
            canvas.drawText(chordText, currentX, y - contentPaint.textSize, chordTextPaint)
            lastChordRightEdge = currentX + chordTextPaint.measureText("$chordText ")

            // Draw the annotated character(s) itself
            canvas.drawText(annotatedChar, currentX, y, contentPaint)
            currentX += contentPaint.measureText(annotatedChar)
        } else {
            // An inline chord's text is its name, hidden under the chord: draw the chord in its place
            canvas.drawText(chordText, currentX, y, chordTextPaint)
            currentX += chordTextPaint.measureText(chordText)
        }

        lastCharIndexInLine = annotationEndInLine
    }

    // Draw any remaining text after the last annotation
    if (lastCharIndexInLine < text.length) {
        canvas.drawText(text.substring(lastCharIndexInLine), currentX, y, contentPaint)
    }
}
