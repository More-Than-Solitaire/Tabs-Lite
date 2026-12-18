package com.gbros.tabslite.data.chord

import androidx.room.ColumnInfo
import androidx.room.Entity
import kotlin.math.max
import kotlin.math.min

/** [tuning] is a [ChordTuning.notes]. */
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
}
