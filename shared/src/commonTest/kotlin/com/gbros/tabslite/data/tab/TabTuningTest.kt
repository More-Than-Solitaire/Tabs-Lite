package com.gbros.tabslite.data.tab

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** Tests of [TabTuning.fromStringOrNull] */
class TabTuningTest {
    @Test
    fun knownTuningsAreFoundByNameOrNotes() {
        assertEquals(TabTuning.DropD, TabTuning.fromStringOrNull("DropD"))
        assertEquals(TabTuning.Standard, TabTuning.fromStringOrNull("E A D G B E"))
        assertEquals(TabTuning.BassStandard, TabTuning.fromStringOrNull("E A D G"))
        assertEquals(TabTuning.UkuleleStandard, TabTuning.fromStringOrNull("G C E A"))
    }

    @Test
    fun unlistedTuningsAreNull() {
        assertNull(TabTuning.fromStringOrNull("C G C F A D"))
        assertNull(TabTuning.fromStringOrNull("Eb Ab Db Gb Bb Eb"))
        assertNull(TabTuning.fromStringOrNull(""))
    }

    @Test
    fun eachTypeOffersItsInstrumentsTunings() {
        assertEquals(TabTuning.Standard, TabTuning.forType(TabType.Chords).first())
        assertEquals(TabTuning.forType(TabType.Chords), TabTuning.forType(TabType.Tabs))
        assertEquals(
            listOf(TabTuning.BassStandard, TabTuning.BassDropD, TabTuning.BassHalfStepDown, TabTuning.BassDropC),
            TabTuning.forType(TabType.Bass),
        )
        assertTrue(TabTuning.forType(TabType.Drums).isEmpty())
        assertTrue(TabTuning.BassStandard !in TabTuning.forType(TabType.Chords))
    }
}
