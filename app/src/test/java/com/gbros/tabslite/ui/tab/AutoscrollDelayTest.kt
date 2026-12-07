package com.gbros.tabslite.ui.tab

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class AutoscrollDelayTest {
    @Test
    fun theSliderGoesFromSlowestToFastest() {
        assertEquals(74f, autoscrollDelayMs(0f), 0.001f)
        assertEquals(1f, autoscrollDelayMs(1f), 0.001f)
    }

    @Test
    fun theMiddleOfTheSliderIsTheDefaultSpeed() {
        assertEquals(15.5f, autoscrollDelayMs(0.5f), 0.001f)
    }

    @Test
    fun movingTheSliderUpNeverScrollsSlower() {
        val delays = (0..100).map { autoscrollDelayMs(it / 100f) }
        delays.zipWithNext().forEach { (before, after) -> assertTrue("$after should be at most $before", after <= before) }
    }

    @Test
    fun theTopOfTheSliderIsAllTheFastestSpeed() {
        // the curve reaches the shortest delay at about 0.83 and is held there (it peaks past it, at about 0.91)
        assertEquals(1f, autoscrollDelayMs(0.85f), 0.001f)
        assertTrue(autoscrollDelayMs(0.8f) > 1f)
    }
}
