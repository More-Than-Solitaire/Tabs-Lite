package com.gbros.tabslite.data.chord

import com.gbros.tabslite.data.servertypes.TabRequestType
import kotlin.test.assertEquals
import kotlin.test.Test

/** Tests of [ChordVariation]: the frets its diagram shows, finger numbers, and shapes read from the server */
class ChordVariationTest {
    /** Standard guitar tuning */
    private val guitar = ChordTuning.standard(Instrument.Guitar)!!

    /** A guitar shape from frets listed string 1 (high e) first; -1 is muted, 0 open */
    private fun shape(vararg frets: Int, bars: List<ChordMarker.Bar> = emptyList()) = ChordVariation(
        varId = "test",
        chordId = "X",
        noteChordMarkers = frets.withIndex().filter { it.value > 0 }.mapTo(ArrayList()) { ChordMarker.Note(fret = it.value, string = it.index + 1) },
        openChordMarkers = frets.withIndex().filter { it.value == 0 }.mapTo(ArrayList()) { ChordMarker.Open(it.index + 1) },
        mutedChordMarkers = frets.withIndex().filter { it.value < 0 }.mapTo(ArrayList()) { ChordMarker.Muted(it.index + 1) },
        barChordMarkers = ArrayList(bars),
        instrument = Instrument.Guitar,
        tuning = guitar.notes,
    )

    @Test
    fun aShapeWithNoFrettedNotesShowsTheFirstThreeFrets() {
        assertEquals(1..3, shape(0, 0, 0, 0, 0, -1).fretRange())
    }

    @Test
    fun anOpenPositionShapeShowsTheFirstThreeFrets() {
        assertEquals(1..3, shape(0, 1, 2, 2, 0, -1).fretRange())
    }

    @Test
    fun aShapeHigherUpTheNeckStartsAtItsLowestFret() {
        val bar = ChordMarker.Bar(fret = 5, startString = 1, endString = 6, finger = Finger.INDEX)
        assertEquals(5..7, shape(5, 5, 6, 7, 7, 5, bars = listOf(bar)).fretRange())
    }

    @Test
    fun aWideShapeShowsEveryFretItUses() {
        assertEquals(3..6, shape(3, 6, -1, -1, -1, -1).fretRange())
    }

    @Test
    fun aHighShapeWithOpenStringsStillStartsNearItsNotes() {
        // open strings don't pull the diagram down to the first fret
        assertEquals(7..9, shape(0, 7, 9, -1, -1, -1).fretRange())
    }

    @Test
    fun fingersAreNumberedFromTheIndexFinger() {
        assertEquals(Finger.INDEX, Finger.fromNumber(1))
        assertEquals(Finger.THUMB, Finger.fromNumber(5))
        assertEquals(Finger.UNKNOWN, Finger.fromNumber(0))
        assertEquals(Finger.UNKNOWN, Finger.fromNumber(-1))
        assertEquals(Finger.UNKNOWN, Finger.fromNumber(6))
    }

    @Test
    fun serverShapesBecomeMarkers() {
        // an F barre chord: strings listed high e first, the barre's fretted notes have no finger
        val info = TabRequestType.ChordInfo.VarInfo(
            id = "F_1",
            frets = listOf(1, 1, 2, 3, 3, 1),
            fingers = listOf(0, 0, 2, 4, 3, 0),
            listCapos = listOf(TabRequestType.ChordInfo.VarInfo.CapoInfo(fret = 1, startString = 0, lastString = 5, finger = 1)),
        )

        val variation = info.toChordVariation("F", guitar)

        assertEquals("f_1", variation.varId)
        assertEquals(
            listOf(
                ChordMarker.Note(fret = 2, string = 3, finger = Finger.MIDDLE),
                ChordMarker.Note(fret = 3, string = 4, finger = Finger.PINKY),
                ChordMarker.Note(fret = 3, string = 5, finger = Finger.RING),
            ),
            variation.noteChordMarkers,
        )
        assertEquals(listOf(ChordMarker.Bar(fret = 1, startString = 1, endString = 6, finger = Finger.INDEX)), variation.barChordMarkers)
        assertEquals(emptyList<ChordMarker.Open>(), variation.openChordMarkers)
        assertEquals(emptyList<ChordMarker.Muted>(), variation.mutedChordMarkers)
    }

    @Test
    fun serverOpenAndMutedStringsBecomeMarkers() {
        val info = TabRequestType.ChordInfo.VarInfo(id = "C_1", frets = listOf(0, 1, 0, 2, 3, -1), fingers = listOf(0, 1, 0, 2, 3, 0))

        val variation = info.toChordVariation("C", guitar)

        assertEquals(listOf(ChordMarker.Open(1), ChordMarker.Open(3)), variation.openChordMarkers)
        assertEquals(listOf(ChordMarker.Muted(6)), variation.mutedChordMarkers)
    }

    @Test
    fun stringPositionsSayWhatToDoOnEachStringFromTheLowest() {
        val c = shape(0, 1, 0, 2, 3, -1).stringPositions(6)
        assertEquals(listOf(6 to null, 5 to 3, 4 to 2, 3 to 0, 2 to 1, 1 to 0), c.map { it.string to it.fret })
    }

    @Test
    fun stringPositionsTakeTheNoteAboveABarAndTheBarElsewhere() {
        val bar = ChordMarker.Bar(fret = 3, startString = 1, endString = 6, finger = Finger.INDEX)
        val shape = shape(-1, -1, -1, -1, -1, -1).copy(
            noteChordMarkers = arrayListOf(ChordMarker.Note(fret = 5, string = 4, finger = Finger.RING)),
            mutedChordMarkers = arrayListOf(ChordMarker.Muted(6)),
            barChordMarkers = arrayListOf(bar),
        )
        val positions = shape.stringPositions(6)
        assertEquals(listOf(null, 3, 5, 3, 3, 3), positions.map { it.fret })
        assertEquals(listOf(Finger.INDEX, Finger.RING), positions.slice(1..2).map { it.finger })
    }
}
