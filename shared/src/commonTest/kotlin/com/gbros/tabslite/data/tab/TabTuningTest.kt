package com.gbros.tabslite.data.tab

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

/** Tests of [TabTuning.fromStringOrNull] */
class TabTuningTest {
    @Test
    fun knownTuningsAreFoundByNameOrNotes() {
        assertEquals(TabTuning.DropD, TabTuning.fromStringOrNull("DropD"))
        assertEquals(TabTuning.Standard, TabTuning.fromStringOrNull("E A D G B E"))
    }

    @Test
    fun unlistedTuningsAreNull() {
        assertNull(TabTuning.fromStringOrNull("G C E A"))
        assertNull(TabTuning.fromStringOrNull("Eb Ab Db Gb Bb Eb"))
    }
}
