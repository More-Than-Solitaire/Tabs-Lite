package com.gbros.tabslite.data.chord

import kotlinx.serialization.Serializable

/**
 * The finger that plays a [ChordMarker.Note] or [ChordMarker.Bar]; [position] is the number drawn
 * in the diagram (1 is the index finger).
 */
@Serializable
enum class Finger(val position: Int) {
    UNKNOWN(-1),
    INDEX(1),
    MIDDLE(2),
    RING(3),
    PINKY(4),
    THUMB(5);

    companion object {
        /** The finger numbered [number] (1 is the index finger, 5 the thumb), or [UNKNOWN] */
        fun fromNumber(number: Int): Finger = entries.firstOrNull { it.position == number && it != UNKNOWN } ?: UNKNOWN
    }
}

/**
 * One mark on a chord diagram. Strings are numbered from 1, the highest-pitched string, and frets
 * from 1, the fret nearest the nut.
 *
 * The property names match the JSON that older app versions stored in `chord_variation` (written
 * by the chrynan chords library), so those rows still read; see [com.gbros.tabslite.data.Converters].
 */
sealed interface ChordMarker {
    /** A fretted note on [string] */
    @Serializable
    data class Note(val fret: Int, val string: Int, val finger: Finger = Finger.UNKNOWN) : ChordMarker

    /** [string] is played open */
    @Serializable
    data class Open(val string: Int) : ChordMarker

    /** [string] isn't played */
    @Serializable
    data class Muted(val string: Int) : ChordMarker

    /** One finger holding [fret] down across the strings from [startString] to [endString] */
    @Serializable
    data class Bar(val fret: Int, val startString: Int, val endString: Int, val finger: Finger = Finger.UNKNOWN) : ChordMarker
}
