package com.gbros.tabslite.ui.tuner

import androidx.compose.animation.animateColorAsState
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.gbros.tabslite.audio.TunerReading
import com.gbros.tabslite.data.chord.ChordNotation
import com.gbros.tabslite.data.tuner.Note
import com.gbros.tabslite.ui.theme.AppTheme
import kotlin.math.roundToInt

/**
 * The detected note in a circle, with how many cents off it is (a check once in tune), or a dash if [reading] is
 * null. The outline goes from the error color to green as the note gets closer to pitch.
 */
@Composable
fun NoteBubble(
    reading: TunerReading?,
    useFlats: Boolean,
    notation: ChordNotation = ChordNotation.English,
    modifier: Modifier = Modifier,
    diameter: Dp = 112.dp,
) {
    val outline by animateColorAsState(targetValue = tuningColor(reading?.cents?.toFloat()), label = "note bubble outline")
    Surface(
        modifier = modifier.size(diameter),
        shape = CircleShape,
        color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(4.dp, outline),
        shadowElevation = 2.dp,
    ) {
        Box(contentAlignment = Alignment.Center) {
            Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center) {
                if (reading == null) {
                    Text(text = "–", style = MaterialTheme.typography.displayMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                } else {
                    Row(verticalAlignment = Alignment.Bottom) {
                        Text(
                            text = Note.name(reading.targetMidi, useFlats, notation),
                            style = MaterialTheme.typography.displayMedium,
                            fontWeight = FontWeight.Medium,
                        )
                        Text(
                            text = Note.octave(reading.targetMidi).toString(),
                            style = MaterialTheme.typography.titleMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    if (reading.inTune) {
                        Icon(imageVector = Icons.Default.Check, contentDescription = null, tint = InTuneColor)
                    } else {
                        Text(
                            text = formatCents(reading.cents),
                            style = MaterialTheme.typography.titleSmall,
                            color = outline,
                        )
                    }
                }
            }
        }
    }
}

/** Formats a cents offset like "+4¢" or "−12¢", clamped to ±99 so it always fits */
fun formatCents(cents: Double): String {
    val rounded = cents.roundToInt().coerceIn(-99, 99)
    return when {
        rounded > 0 -> "+$rounded¢"
        rounded < 0 -> "−${-rounded}¢"
        else -> "0¢"
    }
}

/** Preview of [NoteBubble] out of tune, in tune and with no reading */
@Preview
@Composable
private fun NoteBubblePreview() {
    AppTheme {
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            NoteBubble(reading = TunerReading(110.3, 45, 4.2, 1, inTune = false), useFlats = false)
            NoteBubble(reading = TunerReading(146.8, 50, 0.4, 2, inTune = true), useFlats = false)
            NoteBubble(reading = null, useFlats = false)
        }
    }
}
