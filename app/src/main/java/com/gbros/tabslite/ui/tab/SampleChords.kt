package com.gbros.tabslite.ui.tab

import com.gbros.tabslite.data.chord.ChordMarker
import com.gbros.tabslite.data.chord.ChordVariation
import com.gbros.tabslite.data.chord.Finger
import com.gbros.tabslite.data.chord.Instrument

/** An open Am on guitar, for previews */
internal val SampleAm = ChordVariation(
    "varid1234", "Am",
    noteChordMarkers = arrayListOf(
        ChordMarker.Note(fret = 1, string = 4, finger = Finger.INDEX),
        ChordMarker.Note(fret = 2, string = 3, finger = Finger.MIDDLE),
        ChordMarker.Note(fret = 2, string = 2, finger = Finger.RING),
    ),
    openChordMarkers = arrayListOf(ChordMarker.Open(1), ChordMarker.Open(5)),
    mutedChordMarkers = arrayListOf(ChordMarker.Muted(6)),
    barChordMarkers = arrayListOf(),
    Instrument.Guitar,
    "E A D G B E",
)

/** A barred Am on guitar, for previews */
internal val SampleBarredAm = ChordVariation(
    "varid1234", "Am",
    noteChordMarkers = arrayListOf(
        ChordMarker.Note(fret = 4, string = 2, finger = Finger.MIDDLE),
        ChordMarker.Note(fret = 5, string = 3, finger = Finger.RING),
        ChordMarker.Note(fret = 5, string = 4, finger = Finger.PINKY),
    ),
    openChordMarkers = arrayListOf(),
    mutedChordMarkers = arrayListOf(ChordMarker.Muted(6)),
    barChordMarkers = arrayListOf(ChordMarker.Bar(fret = 3, startString = 1, endString = 5, finger = Finger.INDEX)),
    Instrument.Guitar,
    "E A D G B E",
)

/** An Am on ukulele, for previews */
internal val SampleUkuleleAm = ChordVariation(
    "varid1234", "Am",
    noteChordMarkers = arrayListOf(ChordMarker.Note(fret = 2, string = 4, finger = Finger.MIDDLE)),
    openChordMarkers = arrayListOf(ChordMarker.Open(1), ChordMarker.Open(2), ChordMarker.Open(3)),
    mutedChordMarkers = arrayListOf(),
    barChordMarkers = arrayListOf(),
    Instrument.Ukulele,
    "G C E A",
)
