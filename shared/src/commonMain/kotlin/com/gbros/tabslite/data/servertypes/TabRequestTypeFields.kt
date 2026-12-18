package com.gbros.tabslite.data.servertypes

import com.gbros.tabslite.data.tab.GUITAR

/**
 * Plain maps, so the types don't depend on Firestore. On reads a missing field keeps its default,
 * unknown fields are ignored, numbers convert between integer and floating point, and a wrong type throws.
 */
object TabRequestTypeFields {

    /**
     * [TabRequestType.readers] and [TabRequestType.shared_via] are left out while empty, since the rules
     * refuse them empty on a new tab; [TabRequestType.instrument] is left out for guitar.
     */
    fun toFields(tab: TabRequestType): Map<String, Any?> = with(tab) {
        val sharing = buildMap {
            if (instrument.isNotBlank() && instrument != GUITAR) put("instrument", instrument)
            if (readers.isNotEmpty()) put("readers", readers)
            if (shared_via.isNotEmpty()) put("shared_via", shared_via)
        }
        sharing + mapOf(
            "id" to id,
            "song_id" to song_id,
            "song_name" to song_name,
            "artist_id" to artist_id,
            "artist_name" to artist_name,
            "type" to type,
            "part" to part,
            "version" to version,
            "votes" to votes,
            "rating" to rating,
            "date" to date,
            "status" to status,
            "tab_access_type" to tab_access_type,
            "tonality_name" to tonality_name,
            "version_description" to version_description,
            "verified" to verified,
            "unique_chords" to unique_chords,
            "difficulty" to difficulty,
            "tuning" to tuning,
            "capo" to capo,
            "is_tab_ml" to is_tab_ml,
            "song_genre" to song_genre,
            "ug_difficulty" to ug_difficulty,
            "versions_count" to versions_count,
            "contributor" to mapOf("user_id" to contributor.user_id, "username" to contributor.username),
            "content" to content,
        )
    }

    /** @throws IllegalArgumentException if a field has the wrong type */
    fun tab(fields: Map<String, Any?>): TabRequestType {
        val default = TabRequestType()
        val read = Reader(fields)
        return TabRequestType(
            id = read.string("id", default.id),
            song_id = read.string("song_id", default.song_id),
            song_name = read.string("song_name", default.song_name),
            artist_id = read.string("artist_id", default.artist_id),
            artist_name = read.string("artist_name", default.artist_name),
            type = read.string("type", default.type),
            instrument = read.string("instrument", default.instrument),
            part = read.string("part", default.part),
            version = read.int("version", default.version),
            votes = read.int("votes", default.votes),
            rating = read.double("rating", default.rating),
            date = read.long("date", default.date),
            status = read.string("status", default.status),
            tab_access_type = read.string("tab_access_type", default.tab_access_type),
            tonality_name = read.string("tonality_name", default.tonality_name),
            version_description = if (fields.containsKey("version_description")) read.stringOrNull("version_description") else default.version_description,
            verified = read.int("verified", default.verified),
            unique_chords = read.string("unique_chords", default.unique_chords),
            difficulty = read.string("difficulty", default.difficulty),
            tuning = read.string("tuning", default.tuning),
            capo = read.int("capo", default.capo),
            is_tab_ml = read.boolean("is_tab_ml", default.is_tab_ml),
            song_genre = read.string("song_genre", default.song_genre),
            ug_difficulty = read.string("ug_difficulty", default.ug_difficulty),
            versions_count = read.int("versions_count", default.versions_count),
            contributor = read.map("contributor")?.let { contributor ->
                val info = Reader(contributor)
                val defaultInfo = TabRequestType.ContributorInfo()
                TabRequestType.ContributorInfo(info.string("user_id", defaultInfo.user_id), info.string("username", defaultInfo.username))
            } ?: default.contributor,
            content = read.string("content", default.content),
            readers = read.stringList("readers"),
            shared_via = read.stringList("shared_via"),
        )
    }

    /** @throws IllegalArgumentException if a field has the wrong type */
    fun chord(fields: Map<String, Any?>): TabRequestType.ChordInfo {
        val read = Reader(fields)
        return TabRequestType.ChordInfo(
            chord = read.string("chord", ""),
            variations = read.list("variations")?.map { item -> variation(Reader(asMap(item, "variations"))) } ?: emptyList(),
        )
    }

    /** Reads one fingering from a chord document's `variations` list */
    private fun variation(read: Reader): TabRequestType.ChordInfo.VarInfo = TabRequestType.ChordInfo.VarInfo(
        id = read.string("id", ""),
        listCapos = read.list("listCapos")?.map { item ->
            val capo = Reader(asMap(item, "listCapos"))
            TabRequestType.ChordInfo.VarInfo.CapoInfo(
                fret = capo.int("fret", 0),
                startString = capo.int("startString", 0),
                lastString = capo.int("lastString", 0),
                finger = capo.int("finger", 0),
            )
        } ?: emptyList(),
        noteIndex = read.int("noteIndex", 0),
        notes = read.intList("notes"),
        frets = read.intList("frets"),
        fingers = read.intList("fingers"),
        fret = read.int("fret", 0),
    )

    /** [value] as a map; throws [IllegalArgumentException] naming the field [name] if it isn't one */
    private fun asMap(value: Any?, name: String): Map<*, *> =
        value as? Map<*, *> ?: throw IllegalArgumentException("Expected a map in '$name', got ${value?.let { it::class.simpleName }}")

    /** Reads typed values from document fields; each throws [IllegalArgumentException] if a field has the wrong type */
    private class Reader(private val fields: Map<*, *>) {
        /** The text field [name], or [default] if it's missing or null */
        fun string(name: String, default: String): String = stringOrNull(name) ?: default

        /** The text field [name], or null if it's missing or null */
        fun stringOrNull(name: String): String? = when (val value = fields[name]) {
            null -> null
            is String -> value
            else -> throw wrongType(name, value, "String")
        }

        /** The boolean field [name], or [default] if it's missing or null */
        fun boolean(name: String, default: Boolean): Boolean = when (val value = fields[name]) {
            null -> default
            is Boolean -> value
            else -> throw wrongType(name, value, "Boolean")
        }

        /** The number field [name] as an Int, or [default] if it's missing or null; a fraction is truncated */
        fun int(name: String, default: Int): Int = fields[name]?.let { toInt(name, it) } ?: default

        /** The number field [name] as a Long, or [default] if it's missing or null */
        fun long(name: String, default: Long): Long = when (val value = fields[name]) {
            null -> default
            is Number -> value.toLong()
            else -> throw wrongType(name, value, "Long")
        }

        /** The number field [name] as a Double, or [default] if it's missing or null */
        fun double(name: String, default: Double): Double = when (val value = fields[name]) {
            null -> default
            is Number -> value.toDouble()
            else -> throw wrongType(name, value, "Double")
        }

        /** The map field [name], or null if it's missing or null */
        fun map(name: String): Map<*, *>? = fields[name]?.let { asMap(it, name) }

        /** The list field [name], or null if it's missing or null */
        fun list(name: String): List<*>? = when (val value = fields[name]) {
            null -> null
            is List<*> -> value
            else -> throw wrongType(name, value, "List")
        }

        /** The list of text [name], or empty if it's missing or null */
        fun stringList(name: String): List<String> =
            list(name)?.map { item -> item as? String ?: throw wrongType(name, item, "String") } ?: emptyList()

        /** The list of numbers [name] as Ints, or empty if it's missing or null */
        fun intList(name: String): List<Int> = list(name)?.map { item -> toInt(name, item ?: throw wrongType(name, null, "Int")) } ?: emptyList()

        /** [value] as an Int; throws if it isn't a number or is out of an Int's range */
        private fun toInt(name: String, value: Any): Int {
            if (value !is Number) throw wrongType(name, value, "Int")
            val asDouble = value.toDouble()
            if (asDouble < Int.MIN_VALUE || asDouble > Int.MAX_VALUE) throw IllegalArgumentException("'$name' is out of range for an Int: $value")
            return value.toInt()
        }

        /** The exception for field [name] holding [value] instead of an [expected] type */
        private fun wrongType(name: String, value: Any?, expected: String) =
            IllegalArgumentException("Expected $expected in '$name', got ${value?.let { it::class.simpleName }}")
    }
}
