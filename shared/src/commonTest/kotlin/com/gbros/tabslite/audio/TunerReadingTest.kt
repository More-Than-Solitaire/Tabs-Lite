package com.gbros.tabslite.audio

import kotlin.test.Test
import kotlin.test.assertEquals

/** Tests of [TunerReading] */
class TunerReadingTest {
    /** A reading of string 1, aiming at A2 (MIDI 45), [cents] off */
    private fun reading(cents: Double, inTune: Boolean = false) =
        TunerReading(hz = 110.0, targetMidi = 45, cents = cents, stringIndex = 1, inTune = inTune)

    @Test
    fun almostInTuneIsWithinFiveCentsEitherWay() {
        assertEquals(true, reading(5.0).almostInTune)
        assertEquals(true, reading(-5.0).almostInTune)
        assertEquals(false, reading(5.1).almostInTune)
        assertEquals(false, reading(-7.0).almostInTune)
    }

    @Test
    fun inTuneIsNotAlmostInTune() {
        assertEquals(false, reading(1.0, inTune = true).almostInTune)
    }
}
