package com.gbros.tabslite.data

import androidx.room.TypeConverter
import com.gbros.tabslite.data.chord.ChordMarker
import com.google.gson.Gson
import kotlinx.serialization.json.Json
import java.util.*

/**
 * Type converters to allow Room to reference complex data types.
 */
class Converters {
    @TypeConverter fun calendarToDatestamp(calendar: Calendar): Long = calendar.timeInMillis

    @TypeConverter fun datestampToCalendar(value: Long): Calendar =
            Calendar.getInstance().apply { timeInMillis = value }

    @TypeConverter
    fun arrayListToJson(value: ArrayList<String>?): String = gson.toJson(value)

    @TypeConverter
    fun jsonToArrayList(value: String) = ArrayList(gson.fromJson(value, Array<String>::class.java).toList())
    
    // Chord markers are stored as JSON arrays. Rows written by older app versions (with the chrynan
    // chords library and Gson) use the same property names plus a few extra ones, such as "type",
    // which are skipped.
    @TypeConverter
    fun fromNoteMarkerSet(markers: ArrayList<ChordMarker.Note>): String = markerJson.encodeToString<List<ChordMarker.Note>>(markers)

    @TypeConverter
    fun fromOpenMarkerSet(markers: ArrayList<ChordMarker.Open>): String = markerJson.encodeToString<List<ChordMarker.Open>>(markers)

    @TypeConverter
    fun fromMutedMarkerSet(markers: ArrayList<ChordMarker.Muted>): String = markerJson.encodeToString<List<ChordMarker.Muted>>(markers)

    @TypeConverter
    fun fromBarMarkerSet(markers: ArrayList<ChordMarker.Bar>): String = markerJson.encodeToString<List<ChordMarker.Bar>>(markers)

    @TypeConverter
    fun toNoteMarkerList(value: String) = ArrayList(markerJson.decodeFromString<List<ChordMarker.Note>>(value))

    @TypeConverter
    fun toOpenMarkerList(value: String) = ArrayList(markerJson.decodeFromString<List<ChordMarker.Open>>(value))

    @TypeConverter
    fun toMutedMarkerList(value: String) = ArrayList(markerJson.decodeFromString<List<ChordMarker.Muted>>(value))

    @TypeConverter
    fun toBarMarkerList(value: String) = ArrayList(markerJson.decodeFromString<List<ChordMarker.Bar>>(value))

    @TypeConverter
    fun fromList(value : List<String>?) = Json.encodeToString(value)

    @TypeConverter
    fun toList(value: String) = Json.decodeFromString<List<String>>(value)

    companion object {
        private val gson = Gson()
        private val markerJson = Json { ignoreUnknownKeys = true }
    }
}