package com.gbros.tabslite.data.tab

import com.gbros.tabslite.data.chord.ChordTuning
import com.gbros.tabslite.data.chord.Instrument
import com.gbros.tabslite.ui.create.NewTabKind
import kotlinx.serialization.json.Json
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

    @Test
    fun eachInstrumentHasTheTuningsItsChordsAreShownIn() {
        for (instrument in Instrument.entries.filter { it != Instrument.Piano }) {
            assertEquals(
                ChordTuning.forInstrument(instrument).map { it.notes to it.name }.toSet(),
                TabTuning.forInstrument(instrument.firestoreId!!).map { it.notes to it.tuningName }.toSet(),
            )
        }
        for (kind in NewTabKind.entries.filter { it.instrument != null }) {
            assertEquals(ChordTuning.standard(kind.instrument!!)?.notes, kind.tunings.first().notes)
        }
    }

    @Test
    fun aKindIsReadFromATabsTypeAndInstrument() {
        assertEquals(NewTabKind.BanjoTabs, NewTabKind.of(TabType.Tabs, "banjo"))
        assertEquals(NewTabKind.BassTabs, NewTabKind.of(TabType.Bass))
        assertEquals(NewTabKind.Chords, NewTabKind.of(TabType.Ukulele))
        // piano has no tablature
        assertEquals(NewTabKind.GuitarTabs, NewTabKind.of(TabType.Tabs, "piano"))
        // drafts could be for another instrument, which was saved as guitar
        assertEquals(NewTabKind.GuitarTabs, Json.decodeFromString(NewTabKind.serializer(), "\"OtherTabs\""))
    }
}
