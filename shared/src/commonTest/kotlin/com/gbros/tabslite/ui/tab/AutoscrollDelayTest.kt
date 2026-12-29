package com.gbros.tabslite.ui.tab

import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlin.test.Test

/** Tests of [autoscrollDelayMs] */
class AutoscrollDelayTest {
    @Test
    fun theSliderGoesFromSlowestToFastest() {
        assertEquals(78.5f, autoscrollDelayMs(0.0001f)!!, 0.05f)
        assertEquals(1.8f, autoscrollDelayMs(1f)!!, 0.001f)
    }

    @Test
    fun theBottomOfTheSliderStopsScrolling() {
        assertNull(autoscrollDelayMs(0f))
        assertNotNull(autoscrollDelayMs(0.01f))
    }

    @Test
    fun theMiddleOfTheSliderIsTheDefaultSpeed() {
        assertEquals(17.2f, autoscrollDelayMs(0.5f)!!, 0.001f)
    }

    @Test
    fun movingTheSliderUpAlwaysScrollsFaster() {
        val delays = (1..100).map { autoscrollDelayMs(it / 100f)!! }
        delays.zipWithNext().forEach { (before, after) -> assertTrue(after < before, "$after should be less than $before") }
    }

    @Test
    fun onlyTheTopOfTheSliderIsTheFastestSpeed() {
        assertTrue(autoscrollDelayMs(0.99f)!! > 1.8f)
        assertTrue(autoscrollDelayMs(0.9f)!! > autoscrollDelayMs(0.95f)!!)
    }

    @Test
    fun positionsOutsideTheSliderAreHeldToItsEnds() {
        assertNull(autoscrollDelayMs(-0.5f))
        assertEquals(1.8f, autoscrollDelayMs(1.5f)!!, 0.001f)
    }

    @Test
    fun stepsLandOnFiftiethsAndStopAtTheEnds() {
        assertEquals(0.54f, autoscrollSpeedStep(0.523f, faster = true))
        assertEquals(0.48f, autoscrollSpeedStep(0.5f, faster = false))
        assertEquals(1f, autoscrollSpeedStep(0.99f, faster = true))
        assertEquals(0f, autoscrollSpeedStep(0f, faster = false))
    }
}
