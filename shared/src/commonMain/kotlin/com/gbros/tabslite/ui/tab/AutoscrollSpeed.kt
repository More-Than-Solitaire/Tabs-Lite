package com.gbros.tabslite.ui.tab

import kotlin.math.log2
import kotlin.math.pow

/**
 * Shortest delay between 1px autoscrolls (fastest speed), in milliseconds
 */
private const val MIN_AUTOSCROLL_DELAY_MS = 1f

/**
 * Delay between 1px autoscrolls with the slider in the middle (the default speed), in milliseconds
 */
private const val MIDDLE_AUTOSCROLL_DELAY_MS = 15f

/**
 * Longest delay between 1px autoscrolls (slowest speed), in milliseconds
 */
private const val MAX_AUTOSCROLL_DELAY_MS = 74f

/**
 * Exponent of the speed curve, chosen so the middle of the slider gives [MIDDLE_AUTOSCROLL_DELAY_MS]
 */
private val AUTOSCROLL_CURVE_EXPONENT =
    log2((MAX_AUTOSCROLL_DELAY_MS - MIN_AUTOSCROLL_DELAY_MS) / (MIDDLE_AUTOSCROLL_DELAY_MS - MIN_AUTOSCROLL_DELAY_MS))

/**
 * The delay between 1px autoscrolls, in milliseconds, for the autoscroll speed slider at
 * [sliderPosition] (0 to 1, where 1 is fastest). It's a power curve through (0, [MAX_AUTOSCROLL_DELAY_MS]),
 * (0.5, [MIDDLE_AUTOSCROLL_DELAY_MS]) and (1, [MIN_AUTOSCROLL_DELAY_MS]). It only reaches the fastest
 * speed at the very top, so every slider position is a different speed.
 */
fun autoscrollDelayMs(sliderPosition: Float): Float {
    val distanceFromFastest = 1f - sliderPosition.coerceIn(0f, 1f)
    return MIN_AUTOSCROLL_DELAY_MS +
        (MAX_AUTOSCROLL_DELAY_MS - MIN_AUTOSCROLL_DELAY_MS) * distanceFromFastest.pow(AUTOSCROLL_CURVE_EXPONENT)
}
