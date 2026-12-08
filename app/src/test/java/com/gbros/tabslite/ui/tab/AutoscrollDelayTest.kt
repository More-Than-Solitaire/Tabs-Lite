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
        assertEquals(15f, autoscrollDelayMs(0.5f), 0.001f)
    }

    @Test
    fun movingTheSliderUpAlwaysScrollsFaster() {
        val delays = (0..100).map { autoscrollDelayMs(it / 100f) }
        delays.zipWithNext().forEach { (before, after) -> assertTrue("$after should be less than $before", after < before) }
    }

    @Test
    fun onlyTheTopOfTheSliderIsTheFastestSpeed() {
        assertTrue(autoscrollDelayMs(0.99f) > 1f)
        assertTrue(autoscrollDelayMs(0.9f) > autoscrollDelayMs(0.95f))
    }

    @Test
    fun positionsOutsideTheSliderAreHeldToItsEnds() {
        assertEquals(74f, autoscrollDelayMs(-0.5f), 0.001f)
        assertEquals(1f, autoscrollDelayMs(1.5f), 0.001f)
    }
}
