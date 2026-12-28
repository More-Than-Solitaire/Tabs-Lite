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
 * ChordPro files have no registered type, so they're created as binary files: a document provider would
 * add `.txt` to the name of a `text/plain` file not named `.txt`.
 */
enum class TabFileFormat(val extension: String, val mimeType: String) {
    Pdf("pdf", "application/pdf"),
    ChordPro("cho", "application/octet-stream"),
    UltimateGuitar("txt", "text/plain"),
    PlainText("txt", "text/plain"),
}

/** [content] is app markup; [capo] is null if the file doesn't say */
data class ImportedTab(val content: String, val capo: Int?)

/**
 * Ultimate Guitar markup puts a line of `[ch]NAME[/ch]` tags above each line of lyrics, placed by column (the tags
 * don't count towards it). Plain text is Ultimate Guitar markup without its tags.
 */
object TabFile {
    /** Starts a chord tag in Ultimate Guitar markup */
    private const val UG_CHORD_START = "[ch]"
    /** Ends a chord tag in Ultimate Guitar markup */
    private const val UG_CHORD_END = "[/ch]"
    /** A byte order mark, removed from the start of a file that's read */
    private const val BYTE_ORDER_MARK = "\uFEFF"

    /** An Ultimate Guitar chord tag; group 1 is the chord's name */
    private val UG_CHORD = Regex("\\[ch](.*?)\\[/ch]")
    /** Any opening or closing Ultimate Guitar `[ch]` or `[tab]` tag */
    private val UG_TAGS = Regex("\\[/?(ch|tab)]")
    // Android's regex engine (ICU) needs a literal } escaped, unlike the JVM's that the unit tests run on
    /** A ChordPro `{name: value}` directive line; group 1 is the name and group 2 the value, if any */
    private val CHORDPRO_DIRECTIVE = Regex("^\\s*\\{\\s*([A-Za-z_-]+)\\s*(?::\\s*(.*?))?\\s*\\}\\s*$")
    /** A ChordPro chord in square brackets; group 1 is what's inside them */
    private val CHORDPRO_CHORD = Regex("\\[([^\\[\\]]*)]")
    /** A run of whitespace */
    private val WHITESPACE = Regex("\\s+")
    /** A run of anything but whitespace */
    private val WORD = Regex("\\S+")

    /**
     * In brackets, a word like `[Chorus]` rather than a chord, unless it's a chord name [ChordSimplifier]
     * understands (`[Cmaj7]`, `[Asus4]`)
     */
    private val WORD_IN_BRACKETS = Regex("[a-z]{3,}")

    /** Tokens a line of chords can have besides chords: bar lines, repeats (`x2`), "no chord" */
    private val CHORD_LINE_FILLER = Regex("[|/\\\\%.()\\-x0-9:]+|N\\.?C\\.?", RegexOption.IGNORE_CASE)

    /** [content] is app markup. PDFs are drawn by `writeTabPdf` instead. */
    fun write(format: TabFileFormat, content: String, songName: String, artistName: String, capo: Int): String = when (format) {
        TabFileFormat.ChordPro -> toChordPro(content, songName, artistName, capo)
        TabFileFormat.UltimateGuitar -> toUgMarkup(content)
        TabFileFormat.PlainText -> toPlainText(content)
        TabFileFormat.Pdf -> throw IllegalArgumentException("PDFs aren't text")
    }

    /** [content] (app markup) as a ChordPro file, with the title, artist and capo as directives when they're set */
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
            // them lined up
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

    /** Chord [name] as ChordPro writes it, in square brackets */
    private fun chordProChord(name: String): String = "[$name]"

    /**
     * [content] as Ultimate Guitar markup: inside `[tab]` blocks, each line of lyrics with chords becomes a line
     * of `[ch]` tags above the lyrics; elsewhere chords stay where they are, as `[ch]` tags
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

    /** [text] with its chord tags written as Ultimate Guitar `[ch]` tags */
    private fun toUgChords(text: String): String = CHORD_TAG.replace(text) { UG_CHORD_START + it.groupValues[1] + UG_CHORD_END }

    /**
     * One line inside a `[tab]` block in Ultimate Guitar markup: a line of chords above the lyrics, or the
     * line itself if it has no chords or is tablature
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

    /** The UG tags don't count towards the columns, so removing them keeps the chords above the right characters */
    fun toPlainText(content: String): String = UG_TAGS.replace(toUgMarkup(content), "")

    /** @throws IllegalArgumentException if the file has no content */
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
     * The `type` of a new tab with this [content] (app markup): [FORM_TABS] if it has more lines of tablature than lines with
     * chords, otherwise [FORM_CHORDS]; null if it has neither, so it may not be a tab at all
     */
    fun formOf(content: String): String? {
        val lines = content.lines()
        val tablature = lines.count { TabMarkup.isTablatureLine(it) }
        val chords = lines.count { CHORD_TAG.containsMatchIn(it) }
        return if (tablature > chords) FORM_TABS else if (chords > 0) FORM_CHORDS else null
    }

    /** Null if the file doesn't name its song, as formats other than ChordPro don't */
    fun songSearch(text: String): String? = songOf(text)?.let { song -> listOfNotNull(song.title, song.artist).joinToString(" ") }

    /** The song a tab file names: a ChordPro file's title, and its artist if it has one */
    data class Song(val title: String, val artist: String?)

    /** Null if the file doesn't name its song, as formats other than ChordPro don't */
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

    /** Whether [text] has a ChordPro directive, or a chord in square brackets on a line that isn't a section header */
    private fun isChordPro(text: String): Boolean = text.lineSequence().any { line ->
        CHORDPRO_DIRECTIVE.matches(line) ||
            (TabMarkupSyntax.sectionName(line) == null && CHORDPRO_CHORD.findAll(line).any { ChordSimplifier.parse(it.groupValues[1]) != null })
    }

    /** A port of the backend's `upgradeUgTabContent`, which converts tabs from the Ultimate Guitar API */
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

    /** [text] with its Ultimate Guitar `[ch]` tags turned into the app's chord tags, where they are */
    private fun fromUgChords(text: String): String = UG_CHORD.replace(text) { TabMarkupSyntax.chordTag(it.groupValues[1]) }

    /** Whether [line] has `[ch]` tags and nothing else but whitespace */
    private fun isUgChordLine(line: String): Boolean = line.contains(UG_CHORD_START) && UG_CHORD.replace(line, "").isBlank()

    /** A `[tab]` block's content with each line of `[ch]` tags merged by column into the line of lyrics below it, if there is one */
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

    /** The tags take up no room, but the chord names do */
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

    /** Tablature is looked for first: the string name in a line like `D |---0---|` would otherwise read as a chord. */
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
     * The end is exclusive. Blank lines are only counted when more tablature follows them (the gap between two staves).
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

    /** Whether [line] has chords and otherwise only bar lines, repeats or "no chord", and isn't tablature */
    private fun isPlainChordLine(line: String): Boolean {
        if (TabMarkup.isTablatureLine(line)) return false
        val tokens = line.trim().split(WHITESPACE).filter { it.isNotEmpty() }
        return tokens.any { isChord(it) } && tokens.all { isChord(it) || CHORD_LINE_FILLER.matches(it) }
    }

    /** [line] with each chord in it wrapped in `[ch]` tags */
    private fun tagPlainChords(line: String): String = WORD.replace(line.trimEnd()) {
        if (isChord(it.value)) UG_CHORD_START + it.value + UG_CHORD_END else it.value
    }

    /** Whether [token] is a chord name [ChordSimplifier] understands */
    private fun isChord(token: String): Boolean = ChordSimplifier.parse(token) != null

    /** The title, artist and other directives are left out: the tab belongs to a song already. */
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

    /** A heading like `[Chorus]`, not a chord by itself in brackets (`[Am]`) */
    private fun isSectionHeader(line: String): Boolean = TabMarkupSyntax.sectionName(line)?.let { ChordSimplifier.parse(it) == null } == true

    /** A ChordPro line of lyrics, with its chords taken out of the text and placed above the characters that followed them */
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

    /** [text] with every line break written as `\n` */
    private fun normalize(text: String): String = text.replace("\r\n", "\n").replace('\r', '\n')
}
