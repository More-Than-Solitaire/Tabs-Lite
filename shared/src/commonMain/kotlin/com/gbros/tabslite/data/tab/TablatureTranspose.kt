package com.gbros.tabslite.data.tab

import com.gbros.tabslite.data.tab.TabMarkupSyntax.TAB_END
import com.gbros.tabslite.data.tab.TabMarkupSyntax.TAB_START

/**
 * The whole tab moves by one shift so the melody keeps its shape. The web app's
 * `web/src/model/tablature.ts` does the same; keep them in step.
 */
object TablatureTranspose {

    /** A string name at the start of a line, followed by a space, bar or colon */
    private val STRING_NAME = Regex("^\\s*[A-Ga-g][#b]?(?=[\\s|:])")

    /** The characters a line of tablature is made of, after its string name */
    private val TAB_BODY = Regex("^[-0-9|:hpbrstvxX/\\\\~()<>\\[\\].*=^PHBRST ]*$")

    /** A repeat count after the last bar (`| x4`) isn't a fret */
    private val REPEAT = Regex("\\|\\s*\\(?\\s*(?:[xX]\\s*\\d+|\\d+\\s*[xX])\\s*\\)?\\s*$")

    /** A run of digits */
    private val DIGITS = Regex("\\d+")

    /** Characters a column can be padded with */
    private const val FILLERS = "- "

    /**
     * [text] is the line as it's rendered, which is what has to stay lined up; [chords] were taken out
     * of it, with the position in [text] each one goes back in at.
     */
    private class TabLine(val lead: String, val text: String, val trail: String, val frets: List<IntRange>, val chords: List<Pair<Int, String>>) {
        /** The fret numbers in [text], in order */
        fun fretValues(): List<Int> = frets.map { text.substring(it).toInt() }
    }

    /**
     * [content] with its tablature's fret numbers moved [halfSteps] up (mod 12), or an octave lower than
     * that when it's more than six and no fret would go below 0. Chord tags are left as they are.
     */
    fun transpose(content: String, halfSteps: Int): String {
        if (halfSteps % 12 == 0) return content

        val lines = content.split('\n')
        val tabLines = lines.map(::parseLine)
        val lowestFret = lowestFret(tabLines) ?: return content
        val shift = shift(lowestFret, halfSteps)

        val result = ArrayList<String>(lines.size)
        var i = 0
        while (i < lines.size) {
            if (tabLines[i] == null) {
                result.add(lines[i])
                i++
                continue
            }
            val stave = ArrayList<TabLine>()
            while (i < lines.size) {
                val tabLine = tabLines[i] ?: break
                stave.add(tabLine)
                i++
            }
            result.addAll(transposeStave(stave, shift))
        }
        return result.joinToString("\n")
    }

    /** How many frets [transpose] moves [content]'s tablature by; [halfSteps] itself if it has none */
    fun shift(content: String, halfSteps: Int): Int =
        lowestFret(content.split('\n').map(::parseLine))?.let { shift(it, halfSteps) } ?: halfSteps

    /** The lowest fret in [lines], or null if there are none */
    private fun lowestFret(lines: List<TabLine?>): Int? = lines.filterNotNull().flatMap { it.fretValues() }.minOrNull()

    /** How many frets tablature whose lowest fret is [lowestFret] moves by */
    private fun shift(lowestFret: Int, halfSteps: Int): Int {
        val semitones = halfSteps.mod(12)
        return if (semitones > 6 && lowestFret >= 12 - semitones) semitones - 12 else semitones
    }

    /**
     * The tab editor edits these lines as a grid. Stricter than
     * [com.gbros.tabslite.data.tab.editor.TabMarkup.isTablatureLine], which only decides what's kept aligned.
     */
    internal fun isStaffLine(line: String): Boolean = parseLine(line) != null

    /** [line] as one line of a stave, or null if it isn't tablature */
    private fun parseLine(line: String): TabLine? {
        var text = line
        var lead = ""
        var trail = ""
        if (text.endsWith('\r')) {
            text = text.dropLast(1)
            trail = "\r"
        }
        if (text.endsWith(TAB_END)) {
            text = text.dropLast(TAB_END.length)
            trail = TAB_END + trail
        }
        if (text.startsWith(TAB_START)) {
            text = text.drop(TAB_START.length)
            lead = TAB_START
        }

        // take out chord tags, which can sit inside a line to put a chord above a note, so they don't count as
        // columns; they're put back where they were afterwards
        val chords = ArrayList<Pair<Int, String>>()
        val plain = StringBuilder()
        var copied = 0
        for (tag in TabMarkupSyntax.CHORD_TAG.findAll(text)) {
            plain.append(text, copied, tag.range.first)
            chords.add(plain.length to tag.value)
            copied = tag.range.last + 1
        }
        text = plain.append(text, copied, text.length).toString()

        val from = STRING_NAME.find(text)?.range?.last?.plus(1) ?: 0
        val to = REPEAT.find(text, from)?.range?.first?.plus(1) ?: text.length
        val body = text.substring(from, to)
        // a string with no notes (e|-----|) is still part of its stave and has to stay lined up with it
        if (!TAB_BODY.matches(body) || body.count { it == '-' } < 2) return null

        // a run of more than two digits isn't a single fret (it's ambiguous), so it's left alone
        val frets = DIGITS.findAll(body).map { it.range }.filter { it.last - it.first < 2 }.map { (it.first + from)..(it.last + from) }.toList()
        return TabLine(lead, text, trail, frets, chords)
    }

    /**
     * The stave's lines with their fret numbers moved by [shift], widening and padding columns so the
     * strings stay lined up
     */
    private fun transposeStave(stave: List<TabLine>, shift: Int): List<String> {
        val columns = ArrayList<IntRange>()
        for (fret in stave.flatMap { it.frets }.sortedBy { it.first }) {
            val previous = columns.lastOrNull()
            if (previous != null && fret.first <= previous.last) {
                columns[columns.size - 1] = previous.first..maxOf(previous.last, fret.last)
            } else {
                columns.add(fret)
            }
        }

        val output = stave.map { StringBuilder() }
        val position = IntArray(stave.size)
        // for each line, how far the text from a column onwards moved: (column, characters added before it)
        val moves = stave.map { ArrayList<Pair<Int, Int>>() }
        val added = IntArray(stave.size)
        for (column in columns) {
            val segments = stave.map { line ->
                if (line.text.length <= column.first) null
                else transposeSegment(line, column.first, minOf(column.last + 1, line.text.length), shift)
            }
            val width = maxOf(column.last + 1 - column.first, segments.maxOf { it?.length ?: 0 })

            stave.forEachIndexed { index, line ->
                val segment = segments[index] ?: return@forEachIndexed
                output[index].append(line.text, position[index], column.first).append(segment)
                // pad the column if there's more of the line after it to keep lined up
                val padding = if (line.text.length > column.last + 1) width - segment.length else 0
                output[index].append(filler(line.text, column).toString().repeat(padding))
                position[index] = minOf(column.last + 1, line.text.length)
                added[index] += segment.length + padding - (position[index] - column.first)
                moves[index].add(column.last + 1 to added[index])
            }
        }

        return stave.mapIndexed { index, line ->
            output[index].append(line.text, position[index], line.text.length)
            // put the chord tags back, last first so the ones before them keep their positions
            for ((at, tag) in line.chords.asReversed()) {
                val moved = at + (moves[index].lastOrNull { (column, _) -> column <= at }?.second ?: 0)
                output[index].insert(moved, tag)
            }
            line.lead + output[index] + line.trail
        }
    }

    /** The part of [line] from [start] to [end], with its fret numbers moved by [shift] */
    private fun transposeSegment(line: TabLine, start: Int, end: Int, shift: Int): String {
        val segment = StringBuilder()
        var position = start
        for (fret in line.frets.filter { it.first >= start && it.last < end }) {
            segment.append(line.text, position, fret.first)
            segment.append(line.text.substring(fret).toInt() + shift)
            position = fret.last + 1
        }
        return segment.append(line.text, position, end).toString()
    }

    /** What to pad a column with: the dash or space next to it, or a dash */
    private fun filler(text: String, column: IntRange): Char {
        val after = text.getOrNull(column.last + 1)
        if (after != null && after in FILLERS) return after
        val before = text.getOrNull(column.first - 1)
        if (before != null && before in FILLERS) return before
        return '-'
    }
}
