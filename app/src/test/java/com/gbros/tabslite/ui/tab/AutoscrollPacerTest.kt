package com.gbros.tabslite.ui.tab

import org.junit.Assert.assertEquals
import org.junit.Test

/** How far [AutoscrollPacer] scrolls each frame */
class AutoscrollPacerTest {
    /** [ms] milliseconds in nanoseconds, the frame times [AutoscrollPacer.pixelsFor] takes */
    private fun ms(ms: Double) = (ms * 1_000_000).toLong()

    /** Total pixels scrolled over [durationMs] of frames [frameMs] apart */
    private fun scrolledOver(durationMs: Double, frameMs: Double, delayMs: Float, pxPerReferencePx: Float = 1f): Int {
        val pacer = AutoscrollPacer(pxPerReferencePx)
        var total = 0
        var t = 0.0
        while (t <= durationMs + 1e-9) {
            total += pacer.pixelsFor(ms(t), delayMs)
            t += frameMs
        }
        return total
    }

    @Test
    fun theFirstFrameDoesNotScroll() {
        assertEquals(0, AutoscrollPacer().pixelsFor(ms(1000.0), 1f))
    }

    @Test
    fun scrollsOnePixelPerDelay() {
        assertEquals(1000, scrolledOver(durationMs = 1000.0, frameMs = 10.0, delayMs = 1f))
        assertEquals(100, scrolledOver(durationMs = 1500.0, frameMs = 10.0, delayMs = 15f))
    }

    @Test
    fun theSpeedIsTheSameAtAnyRefreshRate() {
        for (delay in listOf(1f, 2.5f, 15f, 74f)) {
            val at120Hz = scrolledOver(durationMs = 6000.0, frameMs = 1000.0 / 120, delayMs = delay)
            val at60Hz = scrolledOver(durationMs = 6000.0, frameMs = 1000.0 / 60, delayMs = delay)
            val at30Hz = scrolledOver(durationMs = 6000.0, frameMs = 1000.0 / 30, delayMs = delay)
            assertEquals(at120Hz.toFloat(), at60Hz.toFloat(), 1f)
            assertEquals(at120Hz.toFloat(), at30Hz.toFloat(), 1f)
        }
    }

    @Test
    fun slowSpeedsCarryFractionsOfAPixelOver() {
        // at 74 ms per pixel, no single 60 Hz frame is a whole pixel, but they add up
        assertEquals(81, scrolledOver(durationMs = 6000.0, frameMs = 1000.0 / 60, delayMs = 74f))
    }

    @Test
    fun aLongGapBetweenFramesDoesNotJump() {
        val pacer = AutoscrollPacer()
        pacer.pixelsFor(ms(0.0), 1f)
        assertEquals(100, pacer.pixelsFor(ms(5000.0), 1f))
    }

    @Test
    fun timeHeldIsNotScrolled() {
        val pacer = AutoscrollPacer()
        pacer.pixelsFor(ms(0.0), 10f)
        pacer.pixelsFor(ms(5.0), 10f)
        pacer.reset()
        assertEquals(0, pacer.pixelsFor(ms(50.0), 10f))
        assertEquals(1, pacer.pixelsFor(ms(60.0), 10f))
    }

    @Test
    fun theSpeedIsTheSameDistanceInDpAtAnyDensity() {
        val reference = scrolledOver(durationMs = 1500.0, frameMs = 10.0, delayMs = 15f)
        val at2x = scrolledOver(durationMs = 1500.0, frameMs = 10.0, delayMs = 15f, pxPerReferencePx = 2f / AUTOSCROLL_REFERENCE_PX_PER_DP)
        val at3_5x = scrolledOver(durationMs = 1500.0, frameMs = 10.0, delayMs = 15f, pxPerReferencePx = 3.5f / AUTOSCROLL_REFERENCE_PX_PER_DP)
        assertEquals(reference / AUTOSCROLL_REFERENCE_PX_PER_DP, at2x / 2f, 1f)
        assertEquals(reference / AUTOSCROLL_REFERENCE_PX_PER_DP, at3_5x / 3.5f, 1f)
    }
}
