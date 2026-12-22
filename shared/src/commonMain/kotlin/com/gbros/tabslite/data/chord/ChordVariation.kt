package com.gbros.tabslite.data.chord

import androidx.room.ColumnInfo
import androidx.room.Entity
import kotlin.math.max
import kotlin.math.min

/** One way to play a chord on a fretted instrument, as stored; [tuning] is a [ChordTuning.notes] */
@Entity(
    tableName = "chord_variation",
    primaryKeys = ["id", "instrument", "tuning"],
)
data class ChordVariation(
    /** The shape's ID; with [instrument] and [tuning], the primary key */
    @ColumnInfo(name = "id") val varId: String,
    /** The name of the chord this is a shape of */
    @ColumnInfo(name = "chord_id") val chordId: String,
    /** The fretted notes */
    @ColumnInfo(name = "note_chord_markers") val noteChordMarkers: ArrayList<ChordMarker.Note>,
    /** The strings played open */
    @ColumnInfo(name = "open_chord_markers") val openChordMarkers: ArrayList<ChordMarker.Open>,
    /** The strings that aren't played */
    @ColumnInfo(name = "muted_chord_markers") val mutedChordMarkers: ArrayList<ChordMarker.Muted>,
    /** The bars, each one finger across several strings */
    @ColumnInfo(name = "bar_chord_markers") val barChordMarkers: ArrayList<ChordMarker.Bar>,
    /** The instrument this shape is for */
    @ColumnInfo(name = "instrument") val instrument: Instrument,
    /** The tuning this shape is for */
    @ColumnInfo(name = "tuning") val tuning: String,
) {

    override fun toString() = varId

    /** At least three frets, from the first fret unless the shape is higher up the neck */
    fun fretRange(): IntRange {
        val frets = noteChordMarkers.map { it.fret } + barChordMarkers.map { it.fret }
        if (frets.isEmpty()) return 1..3
        val lowest = frets.min()
        val highest = frets.max()
        val start = min(lowest, max(highest - 2, 1)).coerceAtLeast(1)
        return start..max(highest, 3)
    }

    /** What to do on each string, from the lowest (highest numbered) of [stringCount]; strings the shape says nothing about are left out */
    fun stringPositions(stringCount: Int): List<StringPosition> = (stringCount downTo 1).mapNotNull { string ->
        val note = noteChordMarkers.filter { it.string == string }.maxByOrNull { it.fret }
        val bar = barChordMarkers.filter { string in min(it.startString, it.endString)..max(it.startString, it.endString) }.maxByOrNull { it.fret }
        when {
            // a bar can reach over a string that isn't played
            mutedChordMarkers.any { it.string == string } -> StringPosition(string, fret = null)
            note != null && note.fret >= (bar?.fret ?: 0) -> StringPosition(string, note.fret, note.finger)
            bar != null -> StringPosition(string, bar.fret, bar.finger)
            openChordMarkers.any { it.string == string } -> StringPosition(string, fret = 0)
            else -> null
        }
    }

    /** What to do on [string] (1 is the highest): hold it down at [fret] with [finger], play it open (0), or not play it (null) */
    data class StringPosition(val string: Int, val fret: Int?, val finger: Finger = Finger.UNKNOWN)
}
