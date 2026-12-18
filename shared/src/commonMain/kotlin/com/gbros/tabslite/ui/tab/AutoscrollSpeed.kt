package com.gbros.tabslite.ui.tab

import kotlin.math.log2
import kotlin.math.pow

/** Shortest delay between 1px autoscrolls (fastest speed, at the top of the slider), in milliseconds */
private const val MIN_AUTOSCROLL_DELAY_MS = 1f

/** Delay between 1px autoscrolls with the slider in the middle (the default speed), in milliseconds */
private const val MIDDLE_AUTOSCROLL_DELAY_MS = 15f

/** Longest delay between 1px autoscrolls (slowest speed, just above the bottom of the slider), in milliseconds */
private const val MAX_AUTOSCROLL_DELAY_MS = 74f

/** Chosen so the middle of the slider gives [MIDDLE_AUTOSCROLL_DELAY_MS] */
private val AUTOSCROLL_CURVE_EXPONENT =
    log2((MAX_AUTOSCROLL_DELAY_MS - MIN_AUTOSCROLL_DELAY_MS) / (MIDDLE_AUTOSCROLL_DELAY_MS - MIN_AUTOSCROLL_DELAY_MS))

/**
 * The delay between 1px autoscrolls for [sliderPosition] 0 to 1 (1 fastest), or null at 0, which
 * stops scrolling (autoscroll stays on, so moving the slider up starts it again).
 */
fun autoscrollDelayMs(sliderPosition: Float): Float? {
    if (sliderPosition <= 0f) return null
    val distanceFromFastest = 1f - sliderPosition.coerceAtMost(1f)
    return MIN_AUTOSCROLL_DELAY_MS +
        (MAX_AUTOSCROLL_DELAY_MS - MIN_AUTOSCROLL_DELAY_MS) * distanceFromFastest.pow(AUTOSCROLL_CURVE_EXPONENT)
}
