package com.gbros.tabslite.data.tab

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

/** Tests of [TabType] reading both the combined names and `type` + `instrument` */
class TabTypeTest {

    @Test
    fun oldCombinedNamesAreRead() {
        assertEquals(TabType.Ukulele, TabType.of("Ukulele Chords"))
        assertEquals(TabType.Bass, TabType.of("Bass Tabs"))
        assertEquals(TabType.Drums, TabType.of("drum tabs"))
        assertEquals(TabType.Chords, TabType.of("Chords"))
        assertEquals(TabType.Tabs, TabType.of(" Tabs "))
    }

    @Test
    fun aTypeAndAnInstrumentAreRead() {
        assertEquals(TabType.Ukulele, TabType.of("Chords", "ukulele"))
        assertEquals(TabType.Bass, TabType.of("Tabs", "bass"))
        assertEquals(TabType.Drums, TabType.of("Tabs", "drums"))
        assertEquals(TabType.Chords, TabType.of("Chords", "guitar"))
        assertEquals(TabType.Chords, TabType.of("Chords", ""))
        assertEquals(TabType.Tabs, TabType.of("Tabs", null))
    }

    @Test
    fun aFormOnAnInstrumentWithNoKindOfItsOwnCountsAsTheForm() {
        assertEquals(TabType.Chords, TabType.of("Chords", "piano"))
        assertEquals(TabType.Tabs, TabType.of("Tabs", "ukulele"))
    }

    @Test
    fun kindsTheAppCantShowAreNull() {
        assertNull(TabType.of("Guitar Pro"))
        assertNull(TabType.of("Guitar Pro", "bass"))
    }

    @Test
    fun aTabsInstrumentIsGuitarWhenItHasNone() {
        assertEquals("guitar", Tab("1", type = "Chords").instrumentId)
        assertEquals("ukulele", Tab("1", type = "Chords", instrument = "ukulele").instrumentId)
        assertEquals("ukulele", Tab("1", type = "Ukulele Chords").instrumentId)
        assertEquals("drums", Tab("1", type = "Tabs", instrument = "drums").instrumentId)
    }

    @Test
    fun splitMakesTheNewShape() {
        assertEquals("Chords" to "ukulele", TabType.split("Ukulele Chords"))
        assertEquals("Tabs" to null, TabType.split("Tabs", "guitar"))
        assertEquals("Chords" to "piano", TabType.split("Chords", "piano"))
        assertEquals("Guitar Pro" to null, TabType.split("Guitar Pro"))
    }
}
