package com.gbros.tabslite.data.tab

/** The names of tab files in a folder: which ones can be imported and what song they name, and what to call exported ones */
object TabFileNames {
    /** The extensions of the text files [TabFile.read] reads: plain text and the ones ChordPro files use */
    private val TAB_EXTENSIONS = setOf("txt", "tab", "cho", "chordpro", "chopro", "crd", "chord", "pro")

    /** The most bytes of UTF-8 a name gets, leaving room for a number and an extension in the 255 most file systems allow */
    private const val MAX_NAME_BYTES = 180

    /** What stands for a character a file system doesn't allow */
    private const val REPLACEMENT = '_'

    /** Characters Windows, Android or iOS don't allow in a file name */
    private const val NOT_ALLOWED = "\\/:*?\"<>|"

    /** Names Windows keeps for devices, whatever the extension */
    private val RESERVED = Regex("(?i)(con|prn|aux|nul|com\\d|lpt\\d)(\\..*)?")

    /** A track number before the song's name: `01 - `, `1. ` or `3) `, but not the one in `99 Luftballons` */
    private val TRACK_NUMBER = Regex("^\\d{1,4}\\s*(-|\\.|\\))\\s+")

    /** What separates a song's name and its artist */
    private val SEPARATOR = Regex("\\s+[-–—]\\s+")

    /** The digits or the text a name is split into, to sort `2` before `10` */
    private val NAME_PART = Regex("\\d+|\\D+")

    /** Whether the file is one Import folder reads, by its extension; hidden files aren't */
    fun isTabFile(fileName: String): Boolean =
        !fileName.startsWith(".") && fileName.substringAfterLast('.', "").lowercase() in TAB_EXTENSIONS

    /**
     * The songs a file's name may mean, likeliest first. `A - B` is song A by B, as this app names its files, or the
     * other way around, as others do; a name without an artist is just a song's.
     */
    fun songsNamedBy(fileName: String): List<TabFile.Song> {
        val base = fileName.substringBeforeLast('.')
        // underscores stand for spaces only in a name without any
        val spaced = if (' ' in base) base else base.replace('_', ' ')
        val name = spaced.trim().replace(TRACK_NUMBER, "").trim()
        val parts = name.split(SEPARATOR, limit = 2).map { it.trim() }.filter { it.isNotEmpty() }
        return when (parts.size) {
            0 -> emptyList()
            1 -> listOf(TabFile.Song(parts[0], null))
            else -> listOf(TabFile.Song(parts[0], parts[1]), TabFile.Song(parts[1], parts[0]))
        }
    }

    /** [name] with what file systems don't allow replaced, and cut short if it's too long; [fallback] if nothing is left */
    fun safeName(name: String, fallback: String): String {
        val allowed = name.map { if (it in NOT_ALLOWED || it.isISOControl()) REPLACEMENT else it }.joinToString("")
        // Windows drops a dot or space at the end, and a dot at the start hides the file elsewhere
        val trimmed = takeBytes(allowed.trim().trimStart('.'), MAX_NAME_BYTES).trimEnd('.', ' ').trimStart()
        return when {
            trimmed.all { it == REPLACEMENT } -> fallback
            RESERVED.matches(trimmed) -> "$REPLACEMENT$trimmed"
            else -> trimmed
        }
    }

    /**
     * The name of a playlist's [number]th song (from 1) of [total]. The number keeps the files in the playlist's order, and
     * keeps two versions of a song apart.
     */
    fun exportName(number: Int, total: Int, songName: String, artistName: String, format: TabFileFormat): String {
        val digits = maxOf(2, total.toString().length)
        val song = listOf(songName, artistName).map { it.trim() }.filter { it.isNotEmpty() }.joinToString(" - ")
        return "${number.toString().padStart(digits, '0')} - ${safeName(song, fallback = "tab")}.${format.extension}"
    }

    /** [name], or if it's in [taken] (in any case), the first of `name (2)`, `name (3)`, ... that isn't */
    fun unusedName(name: String, taken: Collection<String>): String {
        val used = taken.mapTo(HashSet()) { it.trim().lowercase() }
        if (name.lowercase() !in used) return name
        return generateSequence(2) { it + 1 }.map { "$name ($it)" }.first { it.lowercase() !in used }
    }

    /** Sorts names as people do: ignoring case, and `2` before `10` */
    val NATURAL_ORDER: Comparator<String> = Comparator { a, b ->
        val partsA = NAME_PART.findAll(a.lowercase()).map { it.value }.toList()
        val partsB = NAME_PART.findAll(b.lowercase()).map { it.value }.toList()
        partsA.zip(partsB).map { (partA, partB) -> compareParts(partA, partB) }.firstOrNull { it != 0 }
            ?: (partsA.size - partsB.size).takeIf { it != 0 }
            ?: a.compareTo(b)
    }

    /** Compares digits by their value, and anything else as text */
    private fun compareParts(a: String, b: String): Int {
        if (!a[0].isDigit() || !b[0].isDigit()) return a.compareTo(b)
        val valueA = a.trimStart('0')
        val valueB = b.trimStart('0')
        return if (valueA.length != valueB.length) valueA.length - valueB.length else valueA.compareTo(valueB)
    }

    /** As much of the start of [text] as fits in [max] bytes of UTF-8, without cutting a character in two */
    private fun takeBytes(text: String, max: Int): String {
        var end = 0
        var bytes = 0
        while (end < text.length) {
            val length = if (text[end].isHighSurrogate() && end + 1 < text.length) 2 else 1
            bytes += text.substring(end, end + length).encodeToByteArray().size
            if (bytes > max) break
            end += length
        }
        return text.substring(0, end)
    }
}
