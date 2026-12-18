package com.gbros.tabslite.ui.tuner

import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.lerp
import kotlin.math.abs

/** Green used for "in tune" in both light and dark themes */
val InTuneColor = Color(0xFF2E9E6A)

/** How far off (in cents) a note has to be to be drawn fully in the "out of tune" color */
private const val FULL_OFF_CENTS = 25f

/** A blend from the theme's error color (far off) to [InTuneColor] (on pitch), or the outline color if [cents] is null */
@Composable
fun tuningColor(cents: Float?): Color {
    if (cents == null) return MaterialTheme.colorScheme.outline
    val fraction = (abs(cents) / FULL_OFF_CENTS).coerceIn(0f, 1f)
    return lerp(InTuneColor, MaterialTheme.colorScheme.error, fraction)
}
