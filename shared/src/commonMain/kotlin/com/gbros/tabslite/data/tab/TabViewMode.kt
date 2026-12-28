package com.gbros.tabslite.data.tab

import com.gbros.tabslite.data.chord.ChordNotation

/** How much of a tab's content is shown */
enum class TabViewMode {
    /** Everything in the tab */
    Default,
    /** The lyrics and section names, without chords and tablature */
    LyricsOnly,
    /** Each section's name and the chords it's played with, without lyrics and tablature */
    ChordMap;

    /**
     * [blocks] as shown in this mode: as many blocks, those with nothing left to show empty, since casting and chord
     * following count on a place in the tab having the same block index in every mode.
     */
    fun blocks(blocks: List<TabContentBlock>, notation: ChordNotation): List<TabContentBlock> = when (this) {
        Default -> blocks
        LyricsOnly -> lyricsOnly(blocks)
        ChordMap -> chordMap(blocks, notation)
    }

    companion object {
        /** The modes that leave something of [blocks] to show: a tab without lyrics has no [LyricsOnly], and one without chords no [ChordMap] */
        fun availableFor(blocks: List<TabContentBlock>): Set<TabViewMode> = buildSet {
            add(Default)
            if (blocks.any { block -> block.content.shownLines().any { it.hasLyrics } }) add(LyricsOnly)
            if (blocks.any { it.content.chords.isNotEmpty() }) add(ChordMap)
        }

        /** About how tall [shown] is, with [compactSpacing] or without, next to [blocks] without, more than 0 and at most 1, so autoscroll can take as long for either */
        fun heightRatio(shown: List<TabContentBlock>, blocks: List<TabContentBlock>, compactSpacing: Boolean = false): Float {
            val full = blocks.sumOf { it.estimatedHeight(compactSpacing = false) }
            if ((shown === blocks && !compactSpacing) || full <= 0.0) return 1f
            return (shown.sumOf { it.estimatedHeight(compactSpacing) } / full).toFloat().coerceIn(MIN_HEIGHT_RATIO, 1f)
        }
    }
}

/** The least [TabViewMode.heightRatio], so autoscroll never all but stops */
private const val MIN_HEIGHT_RATIO = 0.1f

/** About how many characters of lyrics fit on a phone's line */
private const val CHARACTERS_PER_LINE = 45

/** The longest name, in characters, a section without one gets from its lyrics */
private const val MAX_LYRICS_NAME_LENGTH = 32

/** Two letters in a row, which chords' names and punctuation left on a line of chords don't have */
private val WORD = Regex("\\p{L}{2,}")

/** What can be left on a line of chords that isn't lyrics: a repeat count, or no chord */
private val PLAYING_MARK = Regex("\\b(?:x\\s?\\d+|\\d+\\s?x|N\\.?C\\b\\.?)", RegexOption.IGNORE_CASE)

/** Two spaces or more, which made room for chords */
private val WIDE_SPACE = Regex("[ \\u00A0]{2,}")

/** One line of a block's text */
private class ShownLine(
    /** Where the line starts in the block's text */
    val start: Int,
    /** The line as shown, without its line break */
    val text: String,
    /** The chords on the line, in order */
    val chords: List<ChordSpan>,
) {
    /** The name in brackets if the line is a section header, otherwise null */
    val sectionName: String? get() = if (chords.isEmpty()) TabMarkupSyntax.sectionName(text)?.trim() else null

    /** Whether the line is one string of tablature */
    val isTablature: Boolean get() = TablatureTranspose.isStaffLine(text)

    /** Where in [text] nothing but a chord is, which isn't there without the chords */
    private fun isOnlyForChord(offset: Int): Boolean = chords.any { chord ->
        val from = chord.start - start
        if (chord.inline) offset in from until chord.end - start else offset == from && text[offset] == TabContent.CHORD_PLACEHOLDER
    }

    /** The offsets in [text] of what's left without the chords and the room made for them */
    val lyricOffsets: List<Int> by lazy {
        if (chords.isEmpty()) return@lazy text.indices.toList()
        val kept = text.indices.filterNot(::isOnlyForChord)
        val words = kept.map { text[it] }.joinToString("")
        val extraSpace = WIDE_SPACE.findAll(words).flatMap { it.range.first + 1..it.range.last }.toSet()
        val content = words.indices.filter { !words[it].isWhitespace() }
        if (content.isEmpty()) emptyList() else (content.first()..content.last()).filter { it !in extraSpace }.map { kept[it] }
    }

    /** The line without its chords */
    val lyrics: String by lazy { lyricOffsets.map { text[it] }.joinToString("") }

    /** Whether there are words to sing (or a note about playing, which looks the same) */
    val hasLyrics: Boolean get() = sectionName == null && !isTablature && WORD.containsMatchIn(PLAYING_MARK.replace(lyrics, ""))
}

/** This text's lines, each with its chords; a chord on a line break goes with the line before it */
private fun TabText.shownLines(): List<ShownLine> {
    val lines = mutableListOf<ShownLine>()
    var start = 0
    for (line in text.split('\n')) {
        val end = start + line.length
        lines += ShownLine(start, line, chords.filter { it.start in start..end }.sortedBy { it.start })
        start = end + 1
    }
    return lines
}

/** A block with nothing to show, keeping the place of one that has nothing in this mode */
private val EMPTY_BLOCK = TabContentBlock(TabText(""), tab = false, compact = true)

/** [TabViewMode.LyricsOnly]'s blocks */
private fun lyricsOnly(blocks: List<TabContentBlock>): List<TabContentBlock> {
    var spacePending = false
    return blocks.map { block ->
        val lines = block.content.shownLines()
        val shown = mutableListOf<ShownLine>()
        for (line in lines) {
            if (line.isTablature || (line.chords.isNotEmpty() && !line.hasLyrics)) continue
            // a line left out between two blank ones would leave both
            if (line.text.isBlank() && (shown.isEmpty() || shown.last().text.isBlank())) continue
            shown += line
        }
        while (shown.lastOrNull()?.text?.isBlank() == true) shown.removeAt(shown.lastIndex)

        val space = spacePending || block.spaceBefore
        if (shown.isEmpty()) {
            spacePending = space
            return@map EMPTY_BLOCK
        }
        spacePending = false
        // nothing taken out of it, so what's lined up in it still is
        if (block.monospace && shown.size == lines.size && block.content.chords.isEmpty()) return@map block.copy(spaceBefore = space)
        TabContentBlock(block.content.lyricsOf(shown), tab = false, spaceBefore = space || shown.first().sectionName != null, compact = true)
    }
}

/** The lyrics of [lines] of this text, with the links in them */
private fun TabText.lyricsOf(lines: List<ShownLine>): TabText {
    val offsets = mutableListOf<Int>()
    val lyrics = StringBuilder()
    for ((i, line) in lines.withIndex()) {
        if (i > 0) {
            lyrics.append('\n')
            offsets += -1
        }
        lyrics.append(line.lyrics)
        line.lyricOffsets.mapTo(offsets) { line.start + it }
    }
    val shownLinks = links.mapNotNull { link ->
        val first = offsets.indexOfFirst { it in link.start until link.end }
        if (first < 0) null else link.copy(start = first, end = offsets.indexOfLast { it in link.start until link.end } + 1)
    }
    return TabText(lyrics.toString(), links = shownLinks)
}

/** A section of the chord map */
private class MapSection(
    /** The index of the block the section starts in */
    val blockIndex: Int,
    /** The section's header as written, or null if it has none */
    val header: String?,
) {
    /** The first line of lyrics, which stands for the name of a section that has none */
    var firstLyrics: String? = null

    /** The chords of each line that has some, without a chord that's the same as the one before it on its line */
    val chordLines = mutableListOf<List<ChordSpan>>()
}

/** [TabViewMode.ChordMap]'s blocks: each section is in the block it starts in */
private fun chordMap(blocks: List<TabContentBlock>, notation: ChordNotation): List<TabContentBlock> {
    val lines = blocks.map { it.content.shownLines() }
    val hasHeaders = lines.any { block -> block.any { it.sectionName != null } }
    val sections = mutableListOf<MapSection>()
    for ((blockIndex, block) in blocks.withIndex()) {
        // without section headers, blank lines are what sets the sections apart
        var startsSection = sections.isEmpty() || (!hasHeaders && block.spaceBefore)
        for (line in lines[blockIndex]) {
            if (line.sectionName != null) {
                sections += MapSection(blockIndex, header = line.text.trim())
                startsSection = false
                continue
            }
            if (line.text.isBlank() && line.chords.isEmpty()) {
                if (!hasHeaders) startsSection = true
                continue
            }
            if (startsSection) sections += MapSection(blockIndex, header = null)
            startsSection = false
            val section = sections.last()
            if (section.firstLyrics == null && line.hasLyrics) section.firstLyrics = line.lyrics
            if (line.chords.isNotEmpty()) section.chordLines += line.chords.filterIndexed { i, chord -> chord.chord != line.chords.getOrNull(i - 1)?.chord }
        }
    }

    val shown = sections.filter { it.header != null || it.chordLines.isNotEmpty() }.groupBy { it.blockIndex }
    return blocks.indices.map { blockIndex ->
        val here = shown[blockIndex] ?: return@map EMPTY_BLOCK
        val text = TabText.build {
            for ((i, section) in here.withIndex()) {
                if (i > 0) append("\n\n")
                appendSection(section, notation)
            }
        }
        TabContentBlock(text, tab = false, spaceBefore = true, compact = true)
    }
}

/** Appends [section]'s name, then its chords on the next line */
private fun TabText.Builder.appendSection(section: MapSection, notation: ChordNotation) {
    val name = section.header ?: section.firstLyrics?.let(::shortened)
    if (name != null) append(name)
    if (section.chordLines.isEmpty()) return
    if (name != null) append('\n')
    for ((i, group) in foldRepeats(section.chordLines).withIndex()) {
        if (i > 0) append(LINE_SEPARATOR)
        // without them, the count would seem to be only for the group's last line
        val brackets = group.count > 1 && group.lines.size > 1
        if (brackets) append("( ")
        for ((j, line) in group.lines.withIndex()) {
            if (j > 0) append(LINE_SEPARATOR)
            for (chord in line) {
                inlineChord(chord.chord, chord.original, notation)
                append(' ')
            }
        }
        if (brackets) append(")")
        if (group.count > 1) append("\u00A0×${group.count} ")
    }
}

/** Between the chords of two lines of the tab. Not a bar line, since tabs don't say where the bars are. */
private const val LINE_SEPARATOR = "· "

/** [lyrics], cut after a word if it's too long for a name */
private fun shortened(lyrics: String): String =
    if (lyrics.length <= MAX_LYRICS_NAME_LENGTH) lyrics else lyrics.take(MAX_LYRICS_NAME_LENGTH).substringBeforeLast(' ').trimEnd(',', '.', ' ') + "…"

/** Lines of chords played [count] times in a row */
private class RepeatedLines(val lines: List<List<ChordSpan>>, val count: Int)

/** [lines] with those repeated right after themselves (one, or several together) only once, picking what shortens them the most from each line on */
private fun foldRepeats(lines: List<List<ChordSpan>>): List<RepeatedLines> {
    val names = lines.map { line -> line.map { it.chord } }
    val folded = mutableListOf<RepeatedLines>()
    var start = 0
    while (start < lines.size) {
        var bestLength = 1
        var bestCount = 1
        for (length in 1..(lines.size - start) / 2) {
            val group = names.subList(start, start + length)
            var count = 1
            while (start + (count + 1) * length <= lines.size && names.subList(start + count * length, start + (count + 1) * length) == group) count++
            if ((count - 1) * length > (bestCount - 1) * bestLength) {
                bestLength = length
                bestCount = count
            }
        }
        folded += RepeatedLines(lines.subList(start, start + bestLength), bestCount)
        start += bestLength * bestCount
    }
    return folded
}

/** About how tall the block is shown, in em, as TabContentBlockView lays it out */
private fun TabContentBlock.estimatedHeight(compactSpacing: Boolean): Double {
    if (content.text.isEmpty()) return 0.0
    val hasSpace = spaceBefore || (!tab && !compact)
    val lineHeight = when {
        !tab -> if (compactSpacing) 1.3 else 1.5
        monospace && content.chords.isEmpty() -> 1.2
        else -> if (compactSpacing) 2.1 else 2.8
    }
    val spacing = if (compactSpacing) 0.5 else 1.0
    val lines = content.text.split('\n').sumOf {
        if (!tab && it.isBlank()) spacing else if (monospace) 1.0 else maxOf(1, (it.length + CHARACTERS_PER_LINE - 1) / CHARACTERS_PER_LINE).toDouble()
    }
    return (if (hasSpace) 1.5 else 0.25) * spacing + lines * lineHeight
}
