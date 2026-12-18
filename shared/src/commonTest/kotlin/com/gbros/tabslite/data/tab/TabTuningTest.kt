package com.gbros.tabslite.data.tab

import com.gbros.tabslite.data.chord.ChordTuning
import com.gbros.tabslite.data.chord.Instrument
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
        assertNull(TabTuning.fromStringOrNull("C G C F A D E"))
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

    @Test
    fun halfStepDownIsSentFlatAndReadEitherWay() {
        assertEquals("Eb Ab Db Gb Bb Eb", TabTuning.HalfStepDown.notes)
        assertEquals(TabTuning.HalfStepDown, TabTuning.fromStringOrNull("D# G# C# F# A# D#"))
        assertEquals(TabTuning.HalfStepDown, TabTuning.fromStringOrNull("Eb Ab Db Gb Bb Eb"))
    }

    // the backend's rules accept a tab's tuning only if its instrument has chord shapes in it
    @Test
    fun eachInstrumentsTabTuningsAreItsChordTunings() {
        for (instrument in listOf(Instrument.Guitar, Instrument.Bass, Instrument.Ukulele)) {
            assertEquals(
                ChordTuning.forInstrument(instrument).map { it.notes }.toSet(),
                TabTuning.entries.filter { it.instrument == instrument }.map { it.notes }.toSet(),
                instrument.name,
            )
        }
    }
}
