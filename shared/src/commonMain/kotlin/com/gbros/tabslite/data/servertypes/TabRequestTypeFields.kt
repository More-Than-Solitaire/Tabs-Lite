package com.gbros.tabslite.data.servertypes

/**
 * Converts [TabRequestType] and its chord types to and from the fields of their Firestore documents
 * (`tabs/{id}` and `chordVariations/{instrument}/{tuning}/{chord}`), as plain maps, so the types
 * themselves don't depend on Firestore. Reads behave like Firestore's own object mapping did: a
 * missing field keeps its default, unknown fields are ignored, numbers convert between integer and
 * floating point types, and a field of the wrong type throws.
 */
object TabRequestTypeFields {

    /**
     * The fields to write for a new tab: every property, under its own name. [TabRequestType.readers]
     * and [TabRequestType.shared_via] are left out while they're empty, since the rules only allow
     * them on private tabs.
     */
    fun toFields(tab: TabRequestType): Map<String, Any?> = with(tab) {
        val sharing = buildMap {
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

    /**
     * Read a tab document
     *
     * @throws IllegalArgumentException if a field has the wrong type
     */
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

    /**
     * Read a chord's fingerings document
     *
     * @throws IllegalArgumentException if a field has the wrong type
     */
    fun chord(fields: Map<String, Any?>): TabRequestType.ChordInfo {
        val read = Reader(fields)
        return TabRequestType.ChordInfo(
            chord = read.string("chord", ""),
            variations = read.list("variations")?.map { item -> variation(Reader(asMap(item, "variations"))) } ?: emptyList(),
        )
    }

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

    private fun asMap(value: Any?, name: String): Map<*, *> =
        value as? Map<*, *> ?: throw IllegalArgumentException("Expected a map in '$name', got ${value?.let { it::class.simpleName }}")

    /**
     * Reads typed values from document fields; a missing or null field gives the default
     */
    private class Reader(private val fields: Map<*, *>) {
        fun string(name: String, default: String): String = stringOrNull(name) ?: default

        fun stringOrNull(name: String): String? = when (val value = fields[name]) {
            null -> null
            is String -> value
            else -> throw wrongType(name, value, "String")
        }

        fun boolean(name: String, default: Boolean): Boolean = when (val value = fields[name]) {
            null -> default
            is Boolean -> value
            else -> throw wrongType(name, value, "Boolean")
        }

        fun int(name: String, default: Int): Int = fields[name]?.let { toInt(name, it) } ?: default

        fun long(name: String, default: Long): Long = when (val value = fields[name]) {
            null -> default
            is Number -> value.toLong()
            else -> throw wrongType(name, value, "Long")
        }

        fun double(name: String, default: Double): Double = when (val value = fields[name]) {
            null -> default
            is Number -> value.toDouble()
            else -> throw wrongType(name, value, "Double")
        }

        fun map(name: String): Map<*, *>? = fields[name]?.let { asMap(it, name) }

        fun list(name: String): List<*>? = when (val value = fields[name]) {
            null -> null
            is List<*> -> value
            else -> throw wrongType(name, value, "List")
        }

        fun stringList(name: String): List<String> =
            list(name)?.map { item -> item as? String ?: throw wrongType(name, item, "String") } ?: emptyList()

        fun intList(name: String): List<Int> = list(name)?.map { item -> toInt(name, item ?: throw wrongType(name, null, "Int")) } ?: emptyList()

        private fun toInt(name: String, value: Any): Int {
            if (value !is Number) throw wrongType(name, value, "Int")
            val asDouble = value.toDouble()
            if (asDouble < Int.MIN_VALUE || asDouble > Int.MAX_VALUE) throw IllegalArgumentException("'$name' is out of range for an Int: $value")
            return value.toInt()
        }

        private fun wrongType(name: String, value: Any?, expected: String) =
            IllegalArgumentException("Expected $expected in '$name', got ${value?.let { it::class.simpleName }}")
    }
}
