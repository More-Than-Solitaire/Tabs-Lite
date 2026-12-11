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
 * Longest delay between 1px autoscrolls (slowest speed), in milliseconds, just above the bottom of
 * the slider
 */
private const val MAX_AUTOSCROLL_DELAY_MS = 74f

/**
 * Exponent of the speed curve, chosen so the middle of the slider gives [MIDDLE_AUTOSCROLL_DELAY_MS]
 */
private val AUTOSCROLL_CURVE_EXPONENT =
    log2((MAX_AUTOSCROLL_DELAY_MS - MIN_AUTOSCROLL_DELAY_MS) / (MIDDLE_AUTOSCROLL_DELAY_MS - MIN_AUTOSCROLL_DELAY_MS))

/**
 * The delay between 1px autoscrolls, in milliseconds, for the autoscroll speed slider at
 * [sliderPosition] (0 to 1, where 1 is fastest), or null at the very bottom of the slider, which
 * stops scrolling (autoscroll stays on, so moving the slider up starts it again).
 *
 * Above the bottom it's a power curve from [MAX_AUTOSCROLL_DELAY_MS] near 0, through
 * (0.5, [MIDDLE_AUTOSCROLL_DELAY_MS]), to (1, [MIN_AUTOSCROLL_DELAY_MS]), so the speed jumps from the
 * slowest to stopped right at the bottom. It only reaches the fastest speed at the very top, so every
 * slider position is a different speed.
 */
fun autoscrollDelayMs(sliderPosition: Float): Float? {
    if (sliderPosition <= 0f) return null
    val distanceFromFastest = 1f - sliderPosition.coerceAtMost(1f)
    return MIN_AUTOSCROLL_DELAY_MS +
        (MAX_AUTOSCROLL_DELAY_MS - MIN_AUTOSCROLL_DELAY_MS) * distanceFromFastest.pow(AUTOSCROLL_CURVE_EXPONENT)
}
