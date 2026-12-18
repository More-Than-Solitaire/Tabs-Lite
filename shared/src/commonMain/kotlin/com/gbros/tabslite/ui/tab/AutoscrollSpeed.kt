package com.gbros.tabslite.ui.tab

import kotlin.math.log2
import kotlin.math.pow

/**
 * Pixels per dp of the screen autoscroll's delays were tuned on; a delay is per reference pixel, 1/2.75 dp, on every screen,
 * so a speed (saved per tab, or sent to a TV) looks the same at any density. iOS's `Autoscroll.pointsPerSecond` uses it too.
 */
const val AUTOSCROLL_REFERENCE_PX_PER_DP = 2.75f

/** Shortest delay between autoscrolls of 1 reference pixel (fastest speed, at the top of the slider), in milliseconds */
private const val MIN_AUTOSCROLL_DELAY_MS = 1f

/** Delay between autoscrolls of 1 reference pixel with the slider in the middle (the default speed), in milliseconds */
private const val MIDDLE_AUTOSCROLL_DELAY_MS = 15f

/** Longest delay between autoscrolls of 1 reference pixel (slowest speed, just above the bottom of the slider), in milliseconds */
private const val MAX_AUTOSCROLL_DELAY_MS = 74f

/** Chosen so the middle of the slider gives [MIDDLE_AUTOSCROLL_DELAY_MS] */
private val AUTOSCROLL_CURVE_EXPONENT =
    log2((MAX_AUTOSCROLL_DELAY_MS - MIN_AUTOSCROLL_DELAY_MS) / (MIDDLE_AUTOSCROLL_DELAY_MS - MIN_AUTOSCROLL_DELAY_MS))

/**
 * The delay between autoscrolls of 1 reference pixel for [sliderPosition] 0 to 1 (1 fastest), or null at 0, which
 * stops scrolling (autoscroll stays on, so moving the slider up starts it again).
 */
fun autoscrollDelayMs(sliderPosition: Float): Float? {
    if (sliderPosition <= 0f) return null
    val distanceFromFastest = 1f - sliderPosition.coerceAtMost(1f)
    return MIN_AUTOSCROLL_DELAY_MS +
        (MAX_AUTOSCROLL_DELAY_MS - MIN_AUTOSCROLL_DELAY_MS) * distanceFromFastest.pow(AUTOSCROLL_CURVE_EXPONENT)
}
