package com.gbros.tabslite.data.tab

import com.gbros.tabslite.data.chord.ChordSimplifier
import com.gbros.tabslite.data.tab.TabMarkupSyntax.CHORD_START
import com.gbros.tabslite.data.tab.TabMarkupSyntax.CHORD_TAG
import com.gbros.tabslite.data.tab.TabMarkupSyntax.TAB_BLOCK
import com.gbros.tabslite.data.tab.TabMarkupSyntax.TAB_END
import com.gbros.tabslite.data.tab.TabMarkupSyntax.TAB_START
import com.gbros.tabslite.data.tab.editor.ChordLine
import com.gbros.tabslite.data.tab.editor.EditorBlock
import com.gbros.tabslite.data.tab.editor.EditorLine
import com.gbros.tabslite.data.tab.editor.PlacedChord
import com.gbros.tabslite.data.tab.editor.RawLine
import com.gbros.tabslite.data.tab.editor.TabDocument
import com.gbros.tabslite.data.tab.editor.TabMarkup

/**
 * The file formats a single tab can be exported to
 *
 * @param extension the file name extension, without the dot
 * @param mimeType the type to create the file with. ChordPro files have no registered type, so they're created as
 * binary files: a document provider would add `.txt` to the name of a `text/plain` file not named `.txt`.
 */
enum class TabFileFormat(val extension: String, val mimeType: String) {
    Pdf("pdf", "application/pdf"),
    ChordPro("cho", "application/octet-stream"),
    UltimateGuitar("txt", "text/plain"),
    PlainText("txt", "text/plain"),
}

/**
 * A tab read from a file: its content as app markup, and its capo if the file says
 */
data class ImportedTab(val content: String, val capo: Int?)

/**
 * Converts tab content between the app's markup and the text formats a tab can be exported to or imported from.
 *
 * The app's markup (see [TabMarkup]) writes chords as `{ch:NAME}` before the character they're played on, inside
 * `[tab]...[/tab]` blocks. The formats are:
 * - **ChordPro**: chords in square brackets inside the lyrics (`[Am]Even if`), with `{directive}` lines for the
 *   title, capo, sections and tablature.
 * - **Ultimate Guitar markup**: a line of `[ch]NAME[/ch]` tags above each line of lyrics, placed by column (the tags
 *   don't count towards it), inside `[tab]...[/tab]` blocks. This is how the Ultimate Guitar API returns tabs.
 * - **Plain text**: Ultimate Guitar markup without its tags, chords above lyrics. Tablature is told apart by its
 *   bar lines and dashes ([TabMarkup.isTablatureLine]).
 */
object TabFile {
    private const val UG_CHORD_START = "[ch]"
    private const val UG_CHORD_END = "[/ch]"
    private const val BYTE_ORDER_MARK = "\uFEFF"

    private val UG_CHORD = Regex("\\[ch](.*?)\\[/ch]")
    private val UG_TAGS = Regex("\\[/?(ch|tab)]")
    // Android's regex engine (ICU) needs a literal } escaped, unlike the JVM's that the unit tests run on
    private val CHORDPRO_DIRECTIVE = Regex("^\\s*\\{\\s*([A-Za-z_-]+)\\s*(?::\\s*(.*?))?\\s*\\}\\s*$")
    private val CHORDPRO_CHORD = Regex("\\[([^\\[\\]]*)]")
    private val WHITESPACE = Regex("\\s+")
    private val WORD = Regex("\\S+")

    /**
     * Three lowercase letters in a row: in brackets, a word like `[Chorus]` rather than a chord, unless it's a chord
     * name [ChordSimplifier] understands (`[Cmaj7]`, `[Asus4]`)
     */
    private val WORD_IN_BRACKETS = Regex("[a-z]{3,}")

    /**
     * Tokens a line of chords can have besides chords: bar lines, repeats (`x2`), "no chord"
     */
    private val CHORD_LINE_FILLER = Regex("[|/\\\\%.()\\-x0-9:]+|N\\.?C\\.?", RegexOption.IGNORE_CASE)

    //#region export

    /**
     * [content] (app markup) as a file in [format]. PDFs are drawn by `writeTabPdf` instead.
     */
    fun write(format: TabFileFormat, content: String, songName: String, artistName: String, capo: Int): String = when (format) {
        TabFileFormat.ChordPro -> toChordPro(content, songName, artistName, capo)
        TabFileFormat.UltimateGuitar -> toUgMarkup(content)
        TabFileFormat.PlainText -> toPlainText(content)
        TabFileFormat.Pdf -> throw IllegalArgumentException("PDFs aren't text")
    }

    fun toChordPro(content: String, songName: String, artistName: String, capo: Int): String {
        val out = mutableListOf<String>()
        if (songName.isNotBlank()) out.add("{title: ${songName.trim()}}")
        if (artistName.isNotBlank()) out.add("{artist: ${artistName.trim()}}")
        if (capo > 0) out.add("{capo: $capo}")
        if (out.isNotEmpty()) out.add("")

        var inTabEnvironment = false
        fun endTab() {
            if (inTabEnvironment) {
                // blank lines after the last stave go after the section
                val blankLines = out.takeLastWhile { it.isEmpty() }.size
                out.add(out.size - blankLines, "{end_of_tab}")
            }
            inTabEnvironment = false
        }

        TabMarkup.parse(content).blocks.forEach { block ->
            // several lines in one [tab] block without chords (a chord chart, say) are shown in a monospace font to keep
            // them lined up, as a tablature section is
            val preformatted = block.inTab && block.lines.count { it.text.isNotBlank() } > 1 &&
                block.lines.none { it is ChordLine && it.chords.isNotEmpty() }
            block.lines.forEach { line ->
                when {
                    (line is RawLine || preformatted) && line.text.isNotBlank() -> {
                        if (!inTabEnvironment) out.add("{start_of_tab}")
                        inTabEnvironment = true
                        out.add(CHORD_TAG.replace(line.text) { chordProChord(it.groupValues[1]) })
                    }
                    // a blank line between two staves stays inside the tablature section
                    line.isBlank -> out.add("")
                    line is ChordLine -> {
                        endTab()
                        val sectionName = line.sectionName
                        out.add(if (sectionName != null) "{comment: $sectionName}" else TabMarkup.serializeLine(line, ::chordProChord))
                    }
                }
            }
        }
        endTab()
        return out.joinToString("\n").trimEnd() + "\n"
    }

    private fun chordProChord(name: String): String = "[$name]"

    /**
     * [content] as Ultimate Guitar markup: inside `[tab]` blocks, each line of lyrics with chords becomes a line of
     * `[ch]` tags above the lyrics; elsewhere chords stay where they are, as `[ch]` tags
     */
    fun toUgMarkup(content: String): String {
        val normalized = normalize(content)
        val out = StringBuilder()
        var lastIndex = 0
        TAB_BLOCK.findAll(normalized).forEach { match ->
            out.append(toUgChords(normalized.substring(lastIndex, match.range.first)))
            out.append(TAB_START)
            out.append(match.groupValues[1].split('\n').joinToString("\n") { ugTabLine(it) })
            out.append(TAB_END)
            lastIndex = match.range.last + 1
        }
        out.append(toUgChords(normalized.substring(lastIndex)))
        return out.toString()
    }

    private fun toUgChords(text: String): String = CHORD_TAG.replace(text) { UG_CHORD_START + it.groupValues[1] + UG_CHORD_END }

    /**
     * One line inside a `[tab]` block in Ultimate Guitar markup: a line of chords above the lyrics, or the line itself
     * if it has no chords or is tablature
     */
    private fun ugTabLine(line: String): String {
        val parsed = TabMarkup.parseLine(line)
        if (parsed !is ChordLine || parsed.chords.isEmpty()) return toUgChords(line)

        val chordLine = StringBuilder()
        var column = 0
        parsed.chords.sortedBy { it.offset }.forEach { chord ->
            // a chord that would touch the one before it moves right, so the two stay readable
            val position = if (column == 0) chord.offset else maxOf(chord.offset, column + 1)
            chordLine.append(" ".repeat(position - column)).append(UG_CHORD_START).append(chord.name).append(UG_CHORD_END)
            column = position + chord.name.length
        }
        return if (parsed.text.isBlank()) chordLine.toString() else "$chordLine\n${parsed.text.trimEnd()}"
    }

    /**
     * [content] as plain text: Ultimate Guitar markup without its tags, which don't count towards the columns, so the
     * chords stay above the right characters
     */
    fun toPlainText(content: String): String = UG_TAGS.replace(toUgMarkup(content), "")

    //#endregion

    //#region import

    /**
     * Read a tab file in any of the text formats (or the app's own markup), telling them apart by their content
     *
     * @throws IllegalArgumentException if the file has no content
     */
    fun read(text: String): ImportedTab {
        val normalized = normalize(text).removePrefix(BYTE_ORDER_MARK)
        val imported = when {
            normalized.contains(CHORD_START) -> ImportedTab(normalized, null)
            normalized.contains(UG_CHORD_START) || normalized.contains(TAB_START) -> ImportedTab(fromUgMarkup(normalized), null)
            isChordPro(normalized) -> fromChordPro(normalized)
            else -> ImportedTab(fromUgMarkup(fromPlainText(normalized)), null)
        }
        if (imported.content.isBlank()) throw IllegalArgumentException("The file has no tab in it")
        return imported.copy(content = imported.content.trim('\n'))
    }

    /**
     * The song a tab file names, as a search for it: a ChordPro file's title, followed by its artist if it has one.
     * Null if the file doesn't name its song, as other formats don't.
     */
    fun songSearch(text: String): String? = songOf(text)?.let { song -> listOfNotNull(song.title, song.artist).joinToString(" ") }

    /**
     * The song a tab file names: a ChordPro file's title, and its artist if it has one
     */
    data class Song(val title: String, val artist: String?)

    /**
     * The song a tab file names, or null if it doesn't name one, as formats other than ChordPro don't
     */
    fun songOf(text: String): Song? {
        var title: String? = null
        var artist: String? = null
        normalize(text).removePrefix(BYTE_ORDER_MARK).lineSequence().forEach { line ->
            val directive = CHORDPRO_DIRECTIVE.matchEntire(line.trimEnd()) ?: return@forEach
            val value = directive.groupValues[2].trim().ifEmpty { return@forEach }
            when (directive.groupValues[1].lowercase()) {
                "title", "t" -> if (title == null) title = value
                "artist" -> if (artist == null) artist = value
            }
        }
        return title?.let { Song(it, artist) }
    }

    private fun isChordPro(text: String): Boolean = text.lineSequence().any { line ->
        CHORDPRO_DIRECTIVE.matches(line) ||
            (TabMarkupSyntax.sectionName(line) == null && CHORDPRO_CHORD.findAll(line).any { ChordSimplifier.parse(it.groupValues[1]) != null })
    }

    /**
     * Ultimate Guitar markup as app markup: inside `[tab]` blocks, a line of `[ch]` tags is merged into the line
     * below it by column; elsewhere `[ch]` tags become chords where they are. A port of the backend's
     * `upgradeUgTabContent`, which converts tabs from the Ultimate Guitar API.
     */
    fun fromUgMarkup(content: String): String {
        val normalized = normalize(content)
        val out = StringBuilder()
        var lastIndex = 0
        TAB_BLOCK.findAll(normalized).forEach { match ->
            out.append(fromUgChords(normalized.substring(lastIndex, match.range.first)))
            out.append(TAB_START).append(fromUgTabBlock(match.groupValues[1])).append(TAB_END)
            lastIndex = match.range.last + 1
        }
        out.append(fromUgChords(normalized.substring(lastIndex)))
        return out.toString()
    }

    private fun fromUgChords(text: String): String = UG_CHORD.replace(text) { TabMarkupSyntax.chordTag(it.groupValues[1]) }

    /** Whether [line] has `[ch]` tags and nothing else but spaces */
    private fun isUgChordLine(line: String): Boolean = line.contains(UG_CHORD_START) && UG_CHORD.replace(line, "").isBlank()

    private fun fromUgTabBlock(block: String): String {
        val lines = block.split('\n')
        val out = mutableListOf<String>()
        var i = 0
        while (i < lines.size) {
            val line = lines[i]
            if (!isUgChordLine(line)) {
                out.add(fromUgChords(line))
                i++
                continue
            }
            val chords = ugChordPositions(line)
            val next = lines.getOrNull(i + 1)
            if (next != null && next.isNotBlank() && !isUgChordLine(next)) {
                // the chords are played on the line below them
                out.add(TabMarkup.serializeLine(ChordLine(fromUgChords(next), chords)))
                i += 2
            } else {
                out.add(TabMarkup.serializeLine(ChordLine("", chords)))
                i++
            }
        }
        return out.joinToString("\n")
    }

    /**
     * The chords in a line of `[ch]` tags, at the columns they show at: the tags take up no room, but the chord names
     * do. (The backend's `mergeChordAndTextLines` leaves the names out too, which moves every chord after the first
     * left by the length of the chords before it.)
     */
    private fun ugChordPositions(line: String): List<PlacedChord> {
        val chords = mutableListOf<PlacedChord>()
        var column = 0
        var lastEnd = 0
        UG_CHORD.findAll(line).forEach { match ->
            column += match.range.first - lastEnd
            val name = match.groupValues[1]
            chords.add(PlacedChord(column, name))
            column += name.length
            lastEnd = match.range.last + 1
        }
        return chords
    }

    /**
     * Plain text as Ultimate Guitar markup:
     * - each run of tablature lines goes in one `[tab]` block, so the staff stays lined up, with the blank lines
     *   between its staves. A line of only chords right above it goes in too, and [fromUgMarkup] puts those chords
     *   in the staff's first line.
     * - each other line of only chords gets its chords tagged, and goes in a `[tab]` block with the line of lyrics
     *   below it
     *
     * Tablature is looked for first: the string name in a line like `D |---0---|` would otherwise read as a chord.
     */
    private fun fromPlainText(text: String): String {
        val lines = text.split('\n')
        val out = mutableListOf<String>()
        var i = 0
        while (i < lines.size) {
            val line = lines[i]
            val chordsAbove = isPlainChordLine(line)
            val staffStart = if (chordsAbove) i + 1 else i
            if (lines.getOrNull(staffStart)?.let { TabMarkup.isTablatureLine(it) } == true) {
                val end = staffEnd(lines, staffStart)
                val chords = if (chordsAbove) listOf(tagPlainChords(line)) else emptyList()
                out.add(TAB_START + (chords + lines.subList(staffStart, end)).joinToString("\n") + TAB_END)
                i = end
                continue
            }
            if (!chordsAbove) {
                out.add(line)
                i++
                continue
            }
            val tagged = tagPlainChords(line)
            val next = lines.getOrNull(i + 1)
            if (next != null && next.isNotBlank() && !isPlainChordLine(next)) {
                out.add("$TAB_START$tagged\n$next$TAB_END")
                i += 2
            } else {
                out.add("$TAB_START$tagged$TAB_END")
                i++
            }
        }
        return out.joinToString("\n")
    }

    /**
     * Where the tablature starting at [start] ends (exclusive): its last tablature line, with blank lines only
     * counted when more tablature follows them (the gap between two staves)
     */
    private fun staffEnd(lines: List<String>, start: Int): Int {
        var end = start + 1
        var i = end
        while (i < lines.size) {
            when {
                TabMarkup.isTablatureLine(lines[i]) -> end = i + 1
                lines[i].isNotBlank() -> break
            }
            i++
        }
        return end
    }

    private fun isPlainChordLine(line: String): Boolean {
        if (TabMarkup.isTablatureLine(line)) return false
        val tokens = line.trim().split(WHITESPACE).filter { it.isNotEmpty() }
        return tokens.any { isChord(it) } && tokens.all { isChord(it) || CHORD_LINE_FILLER.matches(it) }
    }

    private fun tagPlainChords(line: String): String = WORD.replace(line.trimEnd()) {
        if (isChord(it.value)) UG_CHORD_START + it.value + UG_CHORD_END else it.value
    }

    private fun isChord(token: String): Boolean = ChordSimplifier.parse(token) != null

    /**
     * A ChordPro file as app markup. Lines with chords go in `[tab]` blocks with each chord before the character it's
     * played on; section directives and comments become headings like `[Chorus]`; `{start_of_tab}` sections are kept
     * as they are. The title, artist and other directives are left out: the tab belongs to a song already.
     */
    fun fromChordPro(text: String): ImportedTab {
        val blocks = mutableListOf<EditorBlock>()
        var capo: Int? = null
        var inTabEnvironment = false

        fun add(line: EditorLine, inTab: Boolean) {
            val last = blocks.lastOrNull()
            if (last != null && last.inTab == inTab) {
                blocks[blocks.lastIndex] = last.copy(lines = last.lines + line)
            } else {
                blocks.add(EditorBlock(inTab, listOf(line)))
            }
        }

        fun addBlank() {
            // a blank line belongs to whichever block came before it; the markup shows it as a gap either way
            val last = blocks.lastOrNull() ?: return
            blocks[blocks.lastIndex] = last.copy(lines = last.lines + if (last.inTab && inTabEnvironment) RawLine("") else ChordLine(""))
        }

        fun heading(name: String) = add(ChordLine("[${name.trim()}]"), inTab = false)

        text.split('\n').forEach { rawLine ->
            val line = rawLine.trimEnd()
            val directive = CHORDPRO_DIRECTIVE.matchEntire(line)
            when {
                directive != null -> {
                    val name = directive.groupValues[1].lowercase()
                    val value = directive.groupValues[2].trim()
                    when (name) {
                        "capo" -> capo = value.toIntOrNull()
                        "comment", "c", "comment_italic", "ci", "comment_box", "cb", "highlight" -> if (value.isNotEmpty()) heading(value)
                        "chorus" -> heading(value.ifEmpty { "Chorus" })
                        "start_of_tab", "sot" -> inTabEnvironment = true
                        "end_of_tab", "eot" -> inTabEnvironment = false
                        "soc" -> heading(value.ifEmpty { "Chorus" })
                        "sov" -> heading(value.ifEmpty { "Verse" })
                        "sob" -> heading(value.ifEmpty { "Bridge" })
                        else -> if (name.startsWith("start_of_") && name != "start_of_grid") {
                            heading(value.ifEmpty { name.removePrefix("start_of_").replaceFirstChar { it.uppercase() } })
                        }
                    }
                }
                inTabEnvironment -> if (line.isBlank()) addBlank() else add(RawLine(line), inTab = true)
                line.trimStart().startsWith("#") -> Unit // a comment in the file
                line.isBlank() -> addBlank()
                isSectionHeader(line) -> add(ChordLine(line.trim()), inTab = false)
                else -> {
                    val parsed = chordProLyricLine(line)
                    // chords above lyrics go in a [tab] block; a line of only chords shows them inline, without an empty
                    // line under them
                    add(parsed, inTab = parsed.chords.isNotEmpty() && parsed.text.isNotBlank())
                }
            }
        }

        val content = if (blocks.isEmpty()) "" else TabMarkup.serialize(TabDocument(blocks))
        return ImportedTab(content, capo)
    }

    /** Whether [line] is a heading like `[Chorus]`, and not a chord by itself in brackets (`[Am]`) */
    private fun isSectionHeader(line: String): Boolean = TabMarkupSyntax.sectionName(line)?.let { ChordSimplifier.parse(it) == null } == true

    private fun chordProLyricLine(line: String): ChordLine {
        val text = StringBuilder()
        val chords = mutableListOf<PlacedChord>()
        var lastEnd = 0
        CHORDPRO_CHORD.findAll(line).forEach { match ->
            text.append(line, lastEnd, match.range.first)
            // [*text] is an annotation rather than a chord, but it's shown the same way
            val name = match.groupValues[1].removePrefix("*").trim()
            when {
                // a heading in a line of text, like "[Chorus] (play loud)", rather than a chord
                ChordSimplifier.parse(name) == null && WORD_IN_BRACKETS.containsMatchIn(name) -> text.append(match.value)
                name.isNotEmpty() -> chords.add(PlacedChord(text.length, name))
            }
            lastEnd = match.range.last + 1
        }
        text.append(line.substring(lastEnd))
        return ChordLine(text.toString(), chords)
    }

    //#endregion

    private fun normalize(text: String): String = text.replace("\r\n", "\n").replace('\r', '\n')
}
