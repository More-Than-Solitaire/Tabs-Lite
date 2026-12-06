package com.gbros.tabslite.view.tuner

import androidx.compose.foundation.Canvas
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import com.gbros.tabslite.ui.theme.AppTheme
import kotlin.math.abs
import kotlin.math.sin

/**
 * How many cents either side of center the trail shows
 */
private const val TRAIL_RANGE_CENTS = 50f
private const val IN_TUNE_BAND_CENTS = 5f

/**
 * A vertical history of pitch readings. The newest reading is at the top and older readings scroll
 * down, so the line shows whether the pitch is drifting or steady. Center is on pitch; left is flat,
 * right is sharp. Readings beyond ±50 cents are pinned to the edges.
 *
 * @param trail Cents readings, oldest first; null entries are silence
 * @param capacity How many readings fit in the height of the trail
 * @param topInset Space at the top (e.g. behind the note bubble) where the newest reading is drawn
 */
@Composable
fun PitchTrail(
    trail: List<Float?>,
    modifier: Modifier = Modifier,
    capacity: Int = 140,
    topInset: Float = 0f,
) {
    val gridColor = MaterialTheme.colorScheme.outlineVariant
    val bandColor = InTuneColor.copy(alpha = 0.18f)
    val offColor = MaterialTheme.colorScheme.error

    Canvas(modifier = modifier) {
        val centerX = size.width / 2
        val halfWidth = size.width / 2
        val usableHeight = (size.height - topInset).coerceAtLeast(1f)
        val step = usableHeight / capacity
        fun xFor(cents: Float) = centerX + (cents.coerceIn(-TRAIL_RANGE_CENTS, TRAIL_RANGE_CENTS) / TRAIL_RANGE_CENTS) * halfWidth

        // in tune band and grid lines every 10 cents
        val bandHalf = halfWidth * IN_TUNE_BAND_CENTS / TRAIL_RANGE_CENTS
        drawRect(bandColor, topLeft = Offset(centerX - bandHalf, 0f), size = Size(bandHalf * 2, size.height))
        for (c in -40..40 step 10) {
            if (c == 0) continue
            val x = xFor(c.toFloat())
            drawLine(gridColor, Offset(x, 0f), Offset(x, size.height), strokeWidth = 1.dp.toPx())
        }
        drawLine(InTuneColor, Offset(centerX, 0f), Offset(centerX, size.height), strokeWidth = 2.dp.toPx())

        // trail: newest at the top, segments colored by how far off they are
        val strokeWidth = 3.dp.toPx()
        var previous: Offset? = null
        var path = Path()
        var pathColor = Color.Unspecified
        val count = trail.size
        for (i in count - 1 downTo 0) {
            val age = count - 1 - i
            val y = topInset + age * step
            if (y > size.height) break
            val cents = trail[i]
            if (cents == null) {
                if (previous != null) drawPath(path, pathColor, style = Stroke(strokeWidth, cap = StrokeCap.Round, join = StrokeJoin.Round))
                previous = null
                path = Path()
                continue
            }
            val point = Offset(xFor(cents), y)
            val color = lerp(InTuneColor, offColor, (abs(cents) / 25f).coerceIn(0f, 1f))
            val faded = color.copy(alpha = 1f - (age.toFloat() / capacity) * 0.7f)
            if (previous == null) {
                path.moveTo(point.x, point.y)
            } else {
                path.lineTo(point.x, point.y)
                // draw in short pieces so the color and fade change along the trail
                if (age % 6 == 0) {
                    drawPath(path, faded, style = Stroke(strokeWidth, cap = StrokeCap.Round, join = StrokeJoin.Round))
                    path = Path().apply { moveTo(point.x, point.y) }
                }
            }
            pathColor = faded
            previous = point
        }
        if (previous != null) drawPath(path, pathColor, style = Stroke(strokeWidth, cap = StrokeCap.Round, join = StrokeJoin.Round))
    }
}

@Preview(widthDp = 300, heightDp = 400)
@Composable
private fun PitchTrailPreview() {
    val trail = List(140) { i ->
        if (i in 20..30) null else (40f * sin(i / 12f) * (1f - i / 140f) + 2f)
    }
    AppTheme {
        PitchTrail(trail = trail, topInset = 120f)
    }
}
