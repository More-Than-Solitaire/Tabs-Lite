package com.gbros.tabslite.ui.tab

import kotlin.test.Test
import kotlin.test.assertEquals

/** Tests of [ChordSpaceBreaks] */
class ChordSpaceBreaksTest {
    /** A space that doesn't break */
    private val nbsp = '\u00A0'
    /** The zero-width break [ChordSpaceBreaks] adds */
    private val zw = ChordSpaceBreaks.BREAK

    @Test
    fun aChordOverASpaceCanWrapWithoutTheWordBeforeIt() {
        // E7 is over the space after "sight": the line may break before that space, not after it
        val breaks = ChordSpaceBreaks.of("sight $nbsp$nbsp", listOf(0, 5, 6, 7))
        assertEquals("sight$zw$nbsp$nbsp$nbsp", breaks.text)
        assertEquals(listOf(5), breaks.breaksBefore)
    }

    @Test
    fun chordsOnLettersOrRightAfterTheWordAreUnchanged() {
        val text = "sight$nbsp$nbsp"
        val breaks = ChordSpaceBreaks.of(text, listOf(0, 5, 6))
        assertEquals(text, breaks.text)
        assertEquals((0..text.length).toList(), (0..text.length).map(breaks::shown))
    }

    @Test
    fun spacesWithNoChordStayPlain() {
        assertEquals("out of", ChordSpaceBreaks.of("out of", listOf(0)).text)
    }

    @Test
    fun indicesMapBothWays() {
        // chords over the spaces at 1 and 4
        val breaks = ChordSpaceBreaks.of("a bc d", listOf(1, 4))
        assertEquals("a$zw${nbsp}bc$zw${nbsp}d", breaks.text)
        assertEquals(listOf(0, 2, 3, 4, 6, 7), (0..5).map(breaks::shown))
        // each character maps back, and a break counts as the space after it
        assertEquals(listOf(0, 1, 1, 2, 3, 4, 4, 5, 6), (0..8).map(breaks::original))
    }
}
