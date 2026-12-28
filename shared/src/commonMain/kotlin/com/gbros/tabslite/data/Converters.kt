package com.gbros.tabslite.data

import androidx.room.TypeConverter
import com.gbros.tabslite.data.chord.ChordMarker
import kotlinx.serialization.json.Json

/** Room type converters for the string lists and chord markers stored as JSON text */
class Converters {
    /** [value] as a JSON array escaped the way Gson escapes it; the text `null` for null */
    @TypeConverter
    fun arrayListToJson(value: ArrayList<String>?): String = GsonCompatibleJson.encodeStrings(value)

    /** The strings in a JSON array; empty for `null` and for no text, the default old migrations gave `tabs.recommended` */
    @TypeConverter
    fun jsonToArrayList(value: String): ArrayList<String> =
        if (value.isEmpty()) ArrayList() else ArrayList(GsonCompatibleJson.decodeStrings(value))
    
    /** [markers] as a JSON array */
    @TypeConverter
    fun fromNoteMarkerSet(markers: ArrayList<ChordMarker.Note>): String = markerJson.encodeToString<List<ChordMarker.Note>>(markers)

    /** [markers] as a JSON array */
    @TypeConverter
    fun fromOpenMarkerSet(markers: ArrayList<ChordMarker.Open>): String = markerJson.encodeToString<List<ChordMarker.Open>>(markers)

    /** [markers] as a JSON array */
    @TypeConverter
    fun fromMutedMarkerSet(markers: ArrayList<ChordMarker.Muted>): String = markerJson.encodeToString<List<ChordMarker.Muted>>(markers)

    /** [markers] as a JSON array */
    @TypeConverter
    fun fromBarMarkerSet(markers: ArrayList<ChordMarker.Bar>): String = markerJson.encodeToString<List<ChordMarker.Bar>>(markers)

    /** The note markers in a JSON array */
    @TypeConverter
    fun toNoteMarkerList(value: String) = ArrayList(markerJson.decodeFromString<List<ChordMarker.Note>>(value))

    /** The open-string markers in a JSON array */
    @TypeConverter
    fun toOpenMarkerList(value: String) = ArrayList(markerJson.decodeFromString<List<ChordMarker.Open>>(value))

    /** The muted-string markers in a JSON array */
    @TypeConverter
    fun toMutedMarkerList(value: String) = ArrayList(markerJson.decodeFromString<List<ChordMarker.Muted>>(value))

    /** The barre markers in a JSON array */
    @TypeConverter
    fun toBarMarkerList(value: String) = ArrayList(markerJson.decodeFromString<List<ChordMarker.Bar>>(value))

    /** [value] as a JSON array, or the text `null` for null */
    @TypeConverter
    fun fromList(value : List<String>?) = Json.encodeToString(value)

    /** The strings in a JSON array */
    @TypeConverter
    fun toList(value: String) = Json.decodeFromString<List<String>>(value)

    companion object {
        /** Skips extra properties, such as "type", that rows written by older app versions (with the chrynan chords library and Gson) have */
        private val markerJson = Json { ignoreUnknownKeys = true }
    }
}