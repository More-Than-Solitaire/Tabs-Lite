package com.gbros.tabslite.data

import com.gbros.tabslite.data.chord.ChordMarker
import com.gbros.tabslite.data.chord.Finger
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Chord markers cached by app versions that used the chrynan chords library must still read. The
 * fixtures are exactly what those versions stored (chrynan 2.4.1 markers written by Gson).
 */
class ConvertersChordMarkerTest {
    private val converters = Converters()

    @Test
    fun readsNotesStoredByOlderVersions() {
        val stored = """[{"fret":1,"finger":"INDEX","string":4,"type":"NOTE"},{"fret":2,"finger":"UNKNOWN","string":3,"type":"NOTE"}]"""
        assertEquals(
            listOf(
                ChordMarker.Note(fret = 1, string = 4, finger = Finger.INDEX),
                ChordMarker.Note(fret = 2, string = 3, finger = Finger.UNKNOWN),
            ),
            converters.toNoteMarkerList(stored),
        )
    }

    @Test
    fun readsOpenStringsStoredByOlderVersions() {
        val stored = """[{"string":1,"type":"OPEN","fret":0}]"""
        assertEquals(listOf(ChordMarker.Open(1)), converters.toOpenMarkerList(stored))
    }

    @Test
    fun readsMutedStringsStoredByOlderVersions() {
        val stored = """[{"string":6,"type":"MUTED"}]"""
        assertEquals(listOf(ChordMarker.Muted(6)), converters.toMutedMarkerList(stored))
    }

    @Test
    fun readsBarsStoredByOlderVersions() {
        val stored = """[{"fret":3,"finger":"INDEX","startString":1,"endString":5,"type":"BAR","string":1}]"""
        assertEquals(
            listOf(ChordMarker.Bar(fret = 3, startString = 1, endString = 5, finger = Finger.INDEX)),
            converters.toBarMarkerList(stored),
        )
    }

    @Test
    fun readsMarkersWithTheirPropertiesInAnyOrder() {
        // some installs stored the properties sorted by name
        assertEquals(
            listOf(ChordMarker.Note(fret = 2, string = 3, finger = Finger.RING)),
            converters.toNoteMarkerList("""[{"finger":"RING","fret":2,"string":3,"type":"NOTE"}]"""),
        )
        assertEquals(
            listOf(ChordMarker.Bar(fret = 5, startString = 1, endString = 6, finger = Finger.INDEX)),
            converters.toBarMarkerList("""[{"endString":6,"finger":"INDEX","fret":5,"startString":1,"string":1,"type":"BAR"}]"""),
        )
        assertEquals(listOf(ChordMarker.Open(2)), converters.toOpenMarkerList("""[{"fret":0,"string":2,"type":"OPEN"}]"""))
    }

    @Test
    fun readsEmptyLists() {
        assertTrue(converters.toNoteMarkerList("[]").isEmpty())
        assertTrue(converters.toBarMarkerList("[]").isEmpty())
    }

    @Test
    fun markersSurviveARoundTrip() {
        val notes = arrayListOf(ChordMarker.Note(fret = 5, string = 2, finger = Finger.PINKY), ChordMarker.Note(fret = 1, string = 1))
        val opens = arrayListOf(ChordMarker.Open(3))
        val mutes = arrayListOf(ChordMarker.Muted(6), ChordMarker.Muted(7))
        val bars = arrayListOf(ChordMarker.Bar(fret = 2, startString = 1, endString = 6, finger = Finger.INDEX))

        assertEquals(notes, converters.toNoteMarkerList(converters.fromNoteMarkerSet(notes)))
        assertEquals(opens, converters.toOpenMarkerList(converters.fromOpenMarkerSet(opens)))
        assertEquals(mutes, converters.toMutedMarkerList(converters.fromMutedMarkerSet(mutes)))
        assertEquals(bars, converters.toBarMarkerList(converters.fromBarMarkerSet(bars)))
    }
}
