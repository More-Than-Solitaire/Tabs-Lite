package com.gbros.tabslite.ui.tab

import kotlin.math.abs

/**
 * Where a phone showing the tab the TV shows should be scrolled to, in content positions ([contentPosition]), between the TV's updates.
 * While the user scrolls the phone it leads, and states the TV sent before catching up are ignored. Times are in ms, from any one clock.
 */
class CastScrollFollower {
    /** The TV's last position taken, or null before the first or while the user leads */
    private var tvPosition: Float? = null

    /** When [tvPosition] arrived */
    private var tvAtMs = 0L

    /** How fast the TV scrolls, in content blocks per millisecond, while it autoscrolls */
    private var velocity = 0f

    /** Where the user last scrolled to, while their scrolling leads */
    private var userPosition: Float? = null

    /** When the user last scrolled */
    private var userAtMs = 0L

    /** Whether the user's scrolling leads, and the TV's states are being ignored */
    val leading: Boolean get() = userPosition != null

    /** The TV said it's at [position] at [nowMs], autoscrolling if [autoscrolling] */
    fun onTvPosition(position: Float, nowMs: Long, autoscrolling: Boolean) {
        val sent = userPosition
        if (sent != null) {
            if (abs(position - sent) > CAUGHT_UP_BLOCKS && nowMs - userAtMs < GRACE_MS) return
            userPosition = null
            tvPosition = null
        }
        val previous = tvPosition
        val elapsed = nowMs - tvAtMs
        velocity = when {
            !autoscrolling -> 0f
            previous == null || elapsed <= 0 -> velocity
            // a jump (a seek, or paging) isn't autoscroll's speed
            abs(position - previous) > MAX_AUTOSCROLL_STEP_BLOCKS -> velocity
            else -> {
                val measured = ((position - previous) / elapsed).coerceAtLeast(0f)
                if (velocity == 0f) measured else velocity * (1 - SMOOTHING) + measured * SMOOTHING
            }
        }
        tvPosition = position
        tvAtMs = nowMs
    }

    /** The user scrolled the phone to [position] at [nowMs]; the phone leads until the TV catches up */
    fun onUserScrolled(position: Float, nowMs: Long) {
        userPosition = position
        userAtMs = nowMs
    }

    /** Where the phone should be at [nowMs], or null to leave it where it is (the user leads, or the TV hasn't said) */
    fun target(nowMs: Long): Float? {
        if (userPosition != null) return null
        val position = tvPosition ?: return null
        val ahead = (nowMs - tvAtMs).coerceIn(0, MAX_GUESS_MS)
        return position + velocity * ahead
    }

    private companion object {
        /** How long after the user last scrolled the TV's states are ignored, unless one shows the TV has caught up */
        const val GRACE_MS = 1_500L

        /** How close, in content blocks, a TV state must be to where the user scrolled to show the TV has caught up */
        const val CAUGHT_UP_BLOCKS = 0.5f

        /** How far ahead of the TV's last state to guess, at most; past it the TV has probably stopped */
        const val MAX_GUESS_MS = 400L

        /** Weight of each new measurement of the TV's speed, which arrives a little unevenly */
        const val SMOOTHING = 0.4f

        /** More than this between two states is a jump, not autoscroll */
        const val MAX_AUTOSCROLL_STEP_BLOCKS = 2f
    }
}
