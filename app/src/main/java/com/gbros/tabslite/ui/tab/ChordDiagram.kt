package com.gbros.tabslite.ui.tab

import com.gbros.tabslite.R
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import android.graphics.Paint
import android.graphics.Rect
import android.graphics.Typeface
import androidx.compose.foundation.Canvas
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.gbros.tabslite.data.chord.ChordTuning
import com.gbros.tabslite.data.chord.ChordVariation
import com.gbros.tabslite.data.chord.Finger
import kotlin.math.max
import kotlin.math.min

/**
 * A fretboard diagram of [variation] over its [ChordVariation.fretRange]: notes and bars, fret numbers, open and muted
 * markers above the strings, and optionally finger numbers and the tuning's notes below the strings. Screen readers
 * get what to do on each string.
 */
@Composable
fun ChordDiagram(
    variation: ChordVariation,
    modifier: Modifier = Modifier,
    showFingerNumbers: Boolean = true,
    showStringLabels: Boolean = true,
    mutedStringText: String = "X",
    openStringText: String = "O",
    labelTextSize: TextUnit = 16.sp,
    noteColor: Color = MaterialTheme.colorScheme.primary,
    noteTextColor: Color = MaterialTheme.colorScheme.onPrimary,
    lineColor: Color = MaterialTheme.colorScheme.onBackground,
    labelColor: Color = lineColor,
) {
    val paint = remember {
        Paint(Paint.ANTI_ALIAS_FLAG).apply {
            typeface = Typeface.DEFAULT
            textAlign = Paint.Align.CENTER
        }
    }
    val tuningLabels = remember(variation.instrument, variation.tuning) {
        ChordTuning.stringLabels(variation.instrument, variation.tuning)
    }
    val frets = remember(variation) { variation.fretRange() }
    val description = chordShapeDescription(variation, tuningLabels.size, showFingerNumbers)
    Canvas(modifier = modifier.semantics { contentDescription = description }) {
        val stringCount = tuningLabels.size
        val fretCount = frets.last - frets.first + 1
        val stringLabels = if (showStringLabels) {
            tuningLabels.withIndex().associate { (index, label) -> index + 1 to label }
        } else {
            emptyMap()
        }
        val fretLabels = frets.map { it.toString() }

        paint.textSize = labelTextSize.toPx()
        val widestFretLabel = fretLabels.maxOf { paint.measureText(it) }
        val layout = chordDiagramLayout(
            width = size.width,
            height = size.height,
            stringCount = stringCount,
            fretCount = fretCount,
            labelBand = paint.textSize * 1.8f,
            sideBand = widestFretLabel + paint.textSize * 0.5f,
            showBottomLabels = stringLabels.isNotEmpty(),
            minLineWidth = 1.dp.toPx(),
        )

        val gridLeft = layout.stringX.first()
        val gridRight = layout.stringX.last()
        layout.fretY.forEach { y ->
            drawLine(lineColor, Offset(gridLeft, y), Offset(gridRight, y), layout.lineWidth, StrokeCap.Square)
        }
        layout.stringX.forEach { x ->
            drawLine(lineColor, Offset(x, layout.fretY.first()), Offset(x, layout.fretY.last()), layout.lineWidth, StrokeCap.Square)
        }

        fretLabels.forEachIndexed { row, label ->
            drawCenteredText(label, layout.fretLabelX, layout.rowCenterY(row + 1), labelColor, paint)
        }
        variation.mutedChordMarkers.filter { it.string in 1..stringCount }.forEach {
            drawCenteredText(mutedStringText, layout.stringX(it.string), layout.topLabelY, labelColor, paint)
        }
        variation.openChordMarkers.filter { it.string in 1..stringCount }.forEach {
            drawCenteredText(openStringText, layout.stringX(it.string), layout.topLabelY, labelColor, paint)
        }
        stringLabels.filterKeys { it in 1..stringCount }.forEach { (string, label) ->
            drawCenteredText(label, layout.stringX(string), layout.bottomLabelY, labelColor, paint)
        }

        val radius = layout.noteDiameter / 2
        val fingerTextSize = layout.noteDiameter * 0.6f
        variation.barChordMarkers.filter {
            it.fret in frets && it.startString in 1..stringCount && it.endString in 1..stringCount
        }.forEach { bar ->
            val y = layout.rowCenterY(bar.fret - frets.first + 1)
            val left = min(layout.stringX(bar.startString), layout.stringX(bar.endString))
            val right = max(layout.stringX(bar.startString), layout.stringX(bar.endString))
            drawRoundRect(
                color = noteColor,
                topLeft = Offset(left - radius, y - radius),
                size = Size(right - left + layout.noteDiameter, layout.noteDiameter),
                cornerRadius = CornerRadius(radius, radius),
            )
            if (showFingerNumbers && bar.finger != Finger.UNKNOWN) {
                paint.textSize = fingerTextSize
                drawCenteredText(bar.finger.position.toString(), (left + right) / 2, y, noteTextColor, paint)
            }
        }
        variation.noteChordMarkers.filter { it.fret in frets && it.string in 1..stringCount }.forEach { note ->
            val center = Offset(
                layout.stringX(note.string),
                layout.rowCenterY(note.fret - frets.first + 1),
            )
            drawCircle(noteColor, radius, center)
            if (showFingerNumbers && note.finger != Finger.UNKNOWN) {
                paint.textSize = fingerTextSize
                drawCenteredText(note.finger.position.toString(), center.x, center.y, noteTextColor, paint)
            }
        }
    }
}

/** What to do on each of the shape's strings, from the lowest, with the finger to use if [withFingers] and it's known */
@Composable
private fun chordShapeDescription(variation: ChordVariation, stringCount: Int, withFingers: Boolean): String {
    val positions = remember(variation, stringCount) { variation.stringPositions(stringCount) }
    return positions.map { position ->
        val fret = position.fret
        when {
            fret == null -> stringResource(R.string.chord_string_muted, position.string)
            fret == 0 -> stringResource(R.string.chord_string_open, position.string)
            withFingers && position.finger != Finger.UNKNOWN ->
                stringResource(R.string.chord_string_fret_finger, position.string, fret, position.finger.position)
            else -> stringResource(R.string.chord_string_fret, position.string, fret)
        }
    }.joinToString("; ")
}

/** Reused bounds of a digit, for [drawCenteredText]. */
private val capHeightBounds = Rect()

/**
 * Draws [text] centred on ([x], [y]), vertically on a digit's height rather than its own glyphs,
 * so labels in a row share a baseline ("e" sits on the same line as "E").
 */
private fun DrawScope.drawCenteredText(text: String, x: Float, y: Float, color: Color, paint: Paint) {
    if (text.isEmpty()) return
    paint.color = color.toArgb()
    paint.getTextBounds("8", 0, 1, capHeightBounds)
    val baseline = y - capHeightBounds.exactCenterY()
    drawIntoCanvas { it.nativeCanvas.drawText(text, x, baseline, paint) }
}

/** Where [chordDiagramLayout] puts a chord diagram's parts, in pixels from the diagram's top left */
internal data class ChordDiagramLayout(
    /** The x of each string's centre line, left to right (the highest string number first) */
    val stringX: List<Float>,
    /** The y of each fret line's centre, top to bottom (the nut first) */
    val fretY: List<Float>,
    /** The diameter of a note's circle, and the height of a bar */
    val noteDiameter: Float,
    /** The stroke width of the fret and string lines */
    val lineWidth: Float,
    /** The x of the centre of the fret numbers, left of the grid */
    val fretLabelX: Float,
    /** The y of the centre of the open and muted markers, above the grid */
    val topLabelY: Float,
    /** The y of the centre of the string labels, below the grid */
    val bottomLabelY: Float,
) {
    /** The x of [string] (1 is the rightmost) */
    fun stringX(string: Int): Float = stringX[stringX.size - string]

    /** The y of the middle of the [row]th fret shown (1 is the top row) */
    fun rowCenterY(row: Int): Float = (fretY[row - 1] + fretY[row]) / 2
}

/**
 * Lays out [stringCount] strings and [fretCount] frets centred in a [width] by [height] box, with [labelBand] rows
 * above (and below if [showBottomLabels]) and [sideBand] columns each side; the grid isn't stretched to the width.
 */
internal fun chordDiagramLayout(
    width: Float,
    height: Float,
    stringCount: Int,
    fretCount: Int,
    labelBand: Float,
    sideBand: Float,
    showBottomLabels: Boolean,
    minLineWidth: Float = 1f,
): ChordDiagramLayout {
    val gaps = (stringCount - 1).coerceAtLeast(1)
    val availableWidth = (width - 2 * sideBand).coerceAtLeast(0f)
    // without labels below the grid, keep a little room so the last fret isn't on the edge
    val bottomBand = if (showBottomLabels) labelBand else labelBand / 4
    val availableHeight = (height - labelBand - bottomBand).coerceAtLeast(0f)

    val fretSpacing = availableHeight / fretCount
    // notes may hang half a note past the outer strings, so the grid's full width is gaps * spacing + one note
    val maxGridWidth = min(availableWidth, availableHeight * 0.75f)
    val stringSpacing = min(maxGridWidth / (gaps + 0.9f), fretSpacing * 0.45f)
    val noteDiameter = min(stringSpacing * 0.9f, fretSpacing * 0.4f)
    val lineWidth = max(noteDiameter / 7, minLineWidth)

    val gridLeft = (width - gaps * stringSpacing) / 2
    val gridTop = labelBand
    val stringX = List(stringCount) { gridLeft + it * stringSpacing }
    val fretY = List(fretCount + 1) { gridTop + it * fretSpacing }

    return ChordDiagramLayout(
        stringX = stringX,
        fretY = fretY,
        noteDiameter = noteDiameter,
        lineWidth = lineWidth,
        fretLabelX = gridLeft - noteDiameter / 2 - sideBand / 2,
        topLabelY = gridTop - labelBand / 2,
        bottomLabelY = fretY.last() + labelBand / 2,
    )
}
