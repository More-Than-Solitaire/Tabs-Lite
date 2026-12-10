package com.gbros.tabslite.data.chord

import android.os.Parcelable
import androidx.room.ColumnInfo
import androidx.room.Entity
import kotlinx.parcelize.Parcelize
import kotlin.math.max
import kotlin.math.min

/**
 * [ChordVariation] is how to play an instance of this particular chord ([chordId]) on [instrument]
 * in [tuning] (a [ChordTuning.notes]).
 */
@Entity(
    tableName = "chord_variation",
    primaryKeys = ["id", "instrument", "tuning"],
)

@Parcelize
data class ChordVariation(
    @ColumnInfo(name = "id") val varId: String,
    @ColumnInfo(name = "chord_id") val chordId: String,
    @ColumnInfo(name = "note_chord_markers") val noteChordMarkers: ArrayList<ChordMarker.Note>,
    @ColumnInfo(name = "open_chord_markers") val openChordMarkers: ArrayList<ChordMarker.Open>,
    @ColumnInfo(name = "muted_chord_markers") val mutedChordMarkers: ArrayList<ChordMarker.Muted>,
    @ColumnInfo(name = "bar_chord_markers") val barChordMarkers: ArrayList<ChordMarker.Bar>,
    @ColumnInfo(name = "instrument") val instrument: Instrument,
    @ColumnInfo(name = "tuning") val tuning: String,
) : Parcelable {

    override fun toString() = varId

    /**
     * The frets a diagram of this shape shows: at least three, from the first fret unless the
     * shape is higher up the neck. A shape with no fretted notes (every string open or muted)
     * shows the first three frets.
     */
    fun fretRange(): IntRange {
        val frets = noteChordMarkers.map { it.fret } + barChordMarkers.map { it.fret }
        if (frets.isEmpty()) return 1..3
        val lowest = frets.min()
        val highest = frets.max()
        val start = min(lowest, max(highest - 2, 1)).coerceAtLeast(1)
        return start..max(highest, 3)
    }
}
