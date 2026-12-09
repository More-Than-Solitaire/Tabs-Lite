package com.gbros.tabslite.ui.tab

import android.graphics.Paint
import android.graphics.Typeface
import android.graphics.pdf.PdfDocument
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.buildAnnotatedString
import com.gbros.tabslite.data.chord.ChordNotation
import com.gbros.tabslite.data.tab.TabContent
import java.io.OutputStream

/**
 * Write a tab to [out] as an A4 PDF: [title] centered at the top, then the tab's lines with each
 * chord drawn above the character it belongs to.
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

private fun drawTab(doc: PdfDocument, title: String, transposedContent: String, notation: ChordNotation) {
    val pageInfo = PdfDocument.PageInfo.Builder(595, 842, 1).create() // A4 page size

    // Margins
    val leftMargin = 40f
    val topMargin = 50f
    val bottomMargin = 50f

    var currentPageNumber = 1

    fun startNewPage(pageNumber: Int): PdfDocument.Page {
        val newPageInfo = PdfDocument.PageInfo.Builder(pageInfo.pageWidth, pageInfo.pageHeight, pageNumber).create()
        return doc.startPage(newPageInfo)
    }

    var page = startNewPage(currentPageNumber)
    var canvas = page.canvas
    var currentY = topMargin

    // draw title
    val titlePaint = Paint().apply {
        typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
        textSize = 18f
        textAlign = Paint.Align.CENTER
        color = android.graphics.Color.BLACK // Explicitly set text color
    }
    val titleX = pageInfo.pageWidth / 2f // center the title on the page
    canvas.drawText(title, titleX, currentY, titlePaint)
    currentY += titlePaint.fontSpacing * 2 // Add some vertical space after the title

    // setup paints for content
    val contentPaint = Paint().apply {
        typeface = Typeface.create(Typeface.DEFAULT, Typeface.NORMAL)
        textSize = 12f
        color = android.graphics.Color.BLACK
    }
    val chordTextPaint = Paint().apply {
        typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
        textSize = 12f
        color = android.graphics.Color.BLACK
    }

    // Each block is a separate line (or group of lines) with its surrounding line breaks trimmed, so join them with newlines,
    // keeping the blank line before a block that starts a new paragraph
    val annotatedContent: AnnotatedString = buildAnnotatedString {
        TabContent(transposedContent, notation).contentBlocks.forEachIndexed { index, block ->
            if (index > 0) append(if (block.spaceBefore) "\n\n" else "\n")
            append(block.content)
        }
    }
    val lineRegex = Regex("(.*)\\R?") // Regex to match a full line including its newline characters; group 1 is the line without them

    lineRegex.findAll(annotatedContent).forEach { lineMatchResult ->
        // The line content without its line break. Trailing spaces are kept because chord annotations can sit on them.
        val line = lineMatchResult.groupValues[1]
        val lineStartOffset = lineMatchResult.range.first

        // Check if there's enough space for both the lyrics and the chords above them, otherwise start a new page
        val requiredSpace = contentPaint.fontSpacing + chordTextPaint.fontSpacing
        if (currentY + requiredSpace > pageInfo.pageHeight - bottomMargin) {
            // Finish current page and start a new one
            doc.finishPage(page)
            page = startNewPage(++currentPageNumber)
            canvas = page.canvas
            currentY = topMargin
        }

        var currentX = leftMargin
        val lineEndOffset = lineStartOffset + line.length

        // Get all chord annotations for the current line
        val lineAnnotations = annotatedContent.getStringAnnotations("chord", lineStartOffset, lineEndOffset)

        var lastCharIndexInLine = 0
        var lastChordRightEdge = 0f // right edge of the last chord drawn above this line, so chords don't overlap
        for (annotation in lineAnnotations) {
            // getStringAnnotations returns annotations that overlap the line, so clamp them to the line's bounds
            val annotationStartInLine = (annotation.start - lineStartOffset).coerceIn(0, line.length)
            val annotationEndInLine = (annotation.end - lineStartOffset).coerceIn(annotationStartInLine, line.length)

            // Draw text before this annotation
            if (annotationStartInLine > lastCharIndexInLine) {
                val textBefore = line.substring(lastCharIndexInLine, annotationStartInLine)
                canvas.drawText(textBefore, currentX, currentY, contentPaint)
                currentX += contentPaint.measureText(textBefore)
            }

            // The character in the main text that the chord is attached to
            val annotatedChar = line.substring(annotationStartInLine, annotationEndInLine)
            val annotatedCharWidth = contentPaint.measureText(annotatedChar)

            // Extract chord name and check if it's an inline chord
            var chordText = annotation.item
            val isInline = chordText.startsWith("{il}")
            if (isInline) {
                chordText = chordText.substring(4)
            }
            chordText = notation.display(chordText)

            // Draw the chord text above the current position
            if (!isInline) {
                val chordY = currentY - contentPaint.textSize // Position above the main text line
                // Push a chord right if it would overlap the previous one, and move the rest of the lyrics with it
                // so the chord stays above the character it belongs to
                currentX = maxOf(currentX, lastChordRightEdge)
                canvas.drawText(chordText, currentX, chordY, chordTextPaint)
                lastChordRightEdge = currentX + chordTextPaint.measureText("$chordText ")

                // Draw the annotated character(s) itself
                canvas.drawText(annotatedChar, currentX, currentY, contentPaint)
                currentX += annotatedCharWidth // Advance currentX
            } else {
                // If it's an inline chord, just draw the chord, not the annotated character
                canvas.drawText(chordText, currentX, currentY, chordTextPaint)
                currentX += chordTextPaint.measureText(chordText)
            }

            lastCharIndexInLine = annotationEndInLine
        }

        // Draw any remaining text after the last annotation
        if (lastCharIndexInLine < line.length) {
            val remainingText = line.substring(lastCharIndexInLine)
            canvas.drawText(remainingText, currentX, currentY, contentPaint)
        }

        // Move to the next line position
        currentY += contentPaint.fontSpacing * 2f // Add extra spacing for lines with chords
    }

    doc.finishPage(page)
}
