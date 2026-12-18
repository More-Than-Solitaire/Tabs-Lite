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

/** The smallest font size, in points, a monospace block shrinks to to fit the page; wider ones are cut into pieces, since a PDF can't scroll */
private const val MIN_MONOSPACE_FONT_SIZE = 7f

/**
 * Writes the tab to [out] as an A4 PDF: [title] at the top, then [transposedContent] (with `{ch:...}` chord tags,
 * already transposed) with its chords.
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

/** One line of a block for the PDF: its text without the line break, and its chords, with offsets from the line's start */
internal data class PdfLine(val text: String, val chords: List<ChordSpan>)

/** This block's lines, each with its chords; a chord on a line break goes with the line before it, just past its text */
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
 * The column each of [line]'s chords is drawn at in a monospace block: above its character, or right of the chord
 * before it, then moved left as little as needed to end by [maxColumns]. The text never moves.
 */
internal fun monospaceChordColumns(line: PdfLine, notation: ChordNotation, maxColumns: Int = Int.MAX_VALUE): List<Int> {
    val names = line.chords.map { notation.display(it.chord) }
    var nextFree = 0
    val columns = line.chords.mapIndexed { i, chord ->
        val column = maxOf(chord.start, nextFree)
        nextFree = column + names[i].length + 1
        column
    }.toIntArray()
    // from the right, pull back the chords that don't fit, keeping a space between them
    var limit = maxColumns
    for (i in columns.indices.reversed()) {
        if (columns[i] + names[i].length > limit) columns[i] = maxOf(0, limit - names[i].length)
        limit = columns[i] - 1
    }
    return columns.toList()
}

/** How many character columns a monospace block needs: its longest line or the furthest a chord reaches, whichever is wider */
internal fun monospaceColumns(lines: List<PdfLine>, notation: ChordNotation): Int = lines.maxOfOrNull { line ->
    val chordEnds = monospaceChordColumns(line, notation).zip(line.chords) { column, chord -> column + notation.display(chord.chord).length }
    maxOf(line.text.trimEnd().length, chordEnds.maxOrNull() ?: 0)
} ?: 0

/** How a monospace block is drawn: at [fontSize], as [chunks] stacked one under another, each the same columns of every line */
internal data class MonospaceLayout(val fontSize: Float, val chunks: List<List<PdfLine>>)

/**
 * Lays out a monospace block (characters [charWidthPerPoint] wide per point) to fit [availableWidth]: at [maxFontSize]
 * or smaller, but below [minFontSize] at [minFontSize] instead, cut into chunks of the columns that fit.
 */
internal fun layoutMonospaceBlock(
    lines: List<PdfLine>,
    notation: ChordNotation,
    charWidthPerPoint: Float,
    availableWidth: Float,
    maxFontSize: Float,
    minFontSize: Float,
): MonospaceLayout {
    val columns = monospaceColumns(lines, notation)
    if (columns == 0 || charWidthPerPoint <= 0f) return MonospaceLayout(maxFontSize, listOf(lines))
    val widthAtMax = columns * charWidthPerPoint * maxFontSize
    if (widthAtMax <= availableWidth) return MonospaceLayout(maxFontSize, listOf(lines))
    val fitted = maxFontSize * availableWidth / widthAtMax
    if (fitted >= minFontSize) return MonospaceLayout(fitted, listOf(lines))
    val columnsPerChunk = (availableWidth / (charWidthPerPoint * minFontSize)).toInt().coerceAtLeast(1)
    return MonospaceLayout(minFontSize, monospaceChunks(lines, columnsPerChunk))
}

/**
 * Cuts every line of a block at the same columns, [columnsPerChunk] at a time, so each chunk keeps the block's
 * alignment; each chord goes with the chunk its start is in.
 */
internal fun monospaceChunks(lines: List<PdfLine>, columnsPerChunk: Int): List<List<PdfLine>> {
    // a chord at the end of a line starts just past its text, so it may need a chunk of its own
    val columns = lines.maxOfOrNull { line -> maxOf(line.text.trimEnd().length, line.chords.maxOfOrNull { it.start + 1 } ?: 0) } ?: 0
    val chunkCount = maxOf(1, (columns + columnsPerChunk - 1) / columnsPerChunk)
    return List(chunkCount) { chunk ->
        val from = chunk * columnsPerChunk
        val to = from + columnsPerChunk
        lines.map { line ->
            PdfLine(
                text = line.text.substring(minOf(from, line.text.length), minOf(to, line.text.length)),
                chords = line.chords.filter { it.start in from until to }.map { it.copy(start = it.start - from, end = it.end - from) },
            )
        }
    }
}

/**
 * Splits a line of lyrics wider than [availableWidth] (as [widthOf] measures a piece with its chords) into pieces that
 * fit, between words where it can; each chord goes with its character.
 */
internal fun wrapLine(line: PdfLine, availableWidth: Float, widthOf: (PdfLine) -> Float): List<PdfLine> {
    val pieces = mutableListOf<PdfLine>()
    var from = 0
    fun piece(to: Int): PdfLine = PdfLine(
        text = line.text.substring(from, to),
        // the last piece also has the chords past the end of the text
        chords = line.chords.filter { it.start >= from && (it.start < to || to == line.text.length) }.map { it.copy(start = it.start - from, end = it.end - from) },
    )
    fun splitsAChord(at: Int) = line.chords.any { it.start < at && at < it.end }
    while (widthOf(piece(line.text.length)) > availableWidth) {
        val fitting = (from + 1 until line.text.length).filter { !splitsAChord(it) }.takeWhile { widthOf(piece(it)) <= availableWidth }
        val to = fitting.lastOrNull { line.text[it - 1].isWhitespace() && !line.text[it].isWhitespace() } ?: fitting.lastOrNull() ?: break
        pieces += piece(to)
        from = to
    }
    return pieces + piece(line.text.length)
}

/** Draws the tab's pages into [doc]. */
private fun drawTab(doc: PdfDocument, title: String, transposedContent: String, notation: ChordNotation) {
    val pageInfo = PdfDocument.PageInfo.Builder(595, 842, 1).create() // A4 page size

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

    val titlePaint = Paint().apply {
        typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
        textSize = 18f
        textAlign = Paint.Align.CENTER
        color = android.graphics.Color.BLACK
    }
    val titleX = pageInfo.pageWidth / 2f
    var titleY = topMargin
    wrapLine(PdfLine(title, emptyList()), availableWidth) { titlePaint.measureText(it.text.trimEnd()) }.forEachIndexed { index, line ->
        if (index > 0) titleY += titlePaint.fontSpacing
        canvas.drawText(line.text.trimEnd(), titleX, titleY, titlePaint)
    }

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
    var currentY = titleY + titlePaint.fontSpacing * 2 - contentPaint.fontSpacing * 2

    /** Move down [advance] to the next line's baseline, starting a new page if it doesn't fit */
    fun nextLine(advance: Float) {
        currentY += advance
        if (currentY > pageInfo.pageHeight - bottomMargin) {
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
            val layout = layoutMonospaceBlock(lines, notation, monoCharWidthPerPoint, availableWidth, CONTENT_FONT_SIZE, MIN_MONOSPACE_FONT_SIZE)
            monoPaint.textSize = layout.fontSize
            monoChordPaint.textSize = layout.fontSize
            val charWidth = monoPaint.measureText("0")
            val maxColumns = (availableWidth / charWidth).toInt()
            // single-spaced unless there are chords to fit between the lines
            val hasChords = block.content.chords.isNotEmpty()
            layout.chunks.forEachIndexed { chunkIndex, chunk ->
                // a blank line between the pieces of a block too wide for the page
                if (chunkIndex > 0) currentY += monoPaint.fontSpacing
                for (line in chunk) {
                    nextLine(if (hasChords) monoPaint.fontSpacing * 2 else monoPaint.fontSpacing)
                    drawMonospaceLine(canvas, line, leftMargin, currentY, charWidth, maxColumns, monoPaint, monoChordPaint, notation)
                }
            }
        } else {
            for (line in lines.flatMap { line -> wrapLine(line, availableWidth) { drawLine(null, it, 0f, 0f, contentPaint, chordTextPaint, notation) } }) {
                nextLine(contentPaint.fontSpacing * 2) // double spaced, with room for chords above the text
                drawLine(canvas, line, leftMargin, currentY, contentPaint, chordTextPaint, notation)
            }
        }
    }

    doc.finishPage(page)
}

/** Draws a line of a monospace block with its baseline at [y], unmoved so its columns line up, with its chords above */
private fun drawMonospaceLine(
    canvas: android.graphics.Canvas,
    line: PdfLine,
    x: Float,
    y: Float,
    charWidth: Float,
    maxColumns: Int,
    textPaint: Paint,
    chordPaint: Paint,
    notation: ChordNotation,
) {
    canvas.drawText(line.text, x, y, textPaint)
    monospaceChordColumns(line, notation, maxColumns).zip(line.chords) { column, chord ->
        canvas.drawText(notation.display(chord.chord), x + column * charWidth, y - textPaint.textSize, chordPaint)
    }
}

/**
 * Draws a line of lyrics at baseline [y] with each chord above its character (inline ones in place), pushing the rest right
 * where chords would overlap; returns where it ends, chords included (a null [canvas] only measures).
 */
private fun drawLine(
    canvas: android.graphics.Canvas?,
    line: PdfLine,
    x: Float,
    y: Float,
    contentPaint: Paint,
    chordTextPaint: Paint,
    notation: ChordNotation,
): Float {
    val text = line.text
    var currentX = x
    var lastCharIndexInLine = 0
    var chordsEnd = x
    var lastChordRightEdge = 0f // right edge of the last chord drawn above this line, so chords don't overlap
    for (annotation in line.chords) {
        // a chord attached to the line break is at the end of the line, with no character under it
        val annotationStartInLine = annotation.start.coerceIn(lastCharIndexInLine, text.length)
        val annotationEndInLine = annotation.end.coerceIn(annotationStartInLine, text.length)

        if (annotationStartInLine > lastCharIndexInLine) {
            val textBefore = text.substring(lastCharIndexInLine, annotationStartInLine)
            canvas?.drawText(textBefore, currentX, y, contentPaint)
            currentX += contentPaint.measureText(textBefore)
        }

        val annotatedChar = text.substring(annotationStartInLine, annotationEndInLine)
        val chordText = notation.display(annotation.chord)

        if (!annotation.inline) {
            // Push a chord right if it would overlap the previous one, and move the rest of the lyrics with it
            // so the chord stays above the character it belongs to
            currentX = maxOf(currentX, lastChordRightEdge)
            canvas?.drawText(chordText, currentX, y - contentPaint.textSize, chordTextPaint)
            chordsEnd = currentX + chordTextPaint.measureText(chordText)
            lastChordRightEdge = currentX + chordTextPaint.measureText("$chordText ")

            canvas?.drawText(annotatedChar, currentX, y, contentPaint)
            currentX += contentPaint.measureText(annotatedChar)
        } else {
            // An inline chord's text is its name, hidden under the chord: draw the chord in its place
            canvas?.drawText(chordText, currentX, y, chordTextPaint)
            currentX += chordTextPaint.measureText(chordText)
        }

        lastCharIndexInLine = annotationEndInLine
    }

    if (lastCharIndexInLine < text.length) {
        val rest = text.substring(lastCharIndexInLine)
        canvas?.drawText(rest, currentX, y, contentPaint)
        currentX += contentPaint.measureText(rest.trimEnd())
    }
    return maxOf(currentX, chordsEnd)
}
