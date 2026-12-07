package com.gbros.tabslite.data.tab

/**
 * Transposes tablature (`e|--3--5h7--|`) by moving every fret number by the same number of half steps,
 * on the same string. Chord tags are left alone; they're transposed separately.
 *
 * - A tablature line is an optional string name (`e`, `D#`) followed only by tab characters (dashes, fret
 *   numbers, bars and techniques such as `h`, `p`, `/`, `x`), with at least two dashes. Consecutive
 *   tablature lines form a stave. A repeat count after the last bar (`| x4`) isn't a fret. Chord tags
 *   inside a line (`e|--{ch:G}3--|`) are kept next to the note they were above.
 * - The whole tab moves by one shift so the melody keeps its shape: [halfSteps] up, or for more than six
 *   half steps up, an octave lower than that when no fret would go below 0.
 * - Columns stay lined up across a stave: when a fret gets wider (9 to 11), the same column gets wider on
 *   every string, and frets that get narrower (10 to 8) are padded so the column keeps its width.
 * - A chord chart row (`Cm   8-10-10-8-8-8`, `Am  x02210`) is a chord name followed by one fret or `x`
 *   for each of 4 to 7 strings. Each row is a chord shape of its own: its frets move (an octave lower
 *   for large shifts when they can) and its chord is renamed with the `renameChord` passed to
 *   [transpose], so the chart keeps matching the song's chords. The space after the name changes to
 *   keep the frets where they were. A row next to a tablature line is part of that stave instead.
 *
 * The web app's `web/src/model/tablature.ts` does the same; keep them in step.
 */
object TablatureTranspose {
    private const val TAB_OPEN = "[tab]"
    private const val TAB_CLOSE = "[/tab]"

    /** A string name at the start of a line, followed by a space, bar or colon */
    private val STRING_NAME = Regex("^\\s*[A-Ga-g][#b]?(?=[\\s|:])")

    /** The characters a line of tablature is made of, after its string name */
    private val TAB_BODY = Regex("^[-0-9|:hpbrstvxX/\\\\~()<>\\[\\].*=^PHBRST ]*$")

    /** A repeat count after the last bar, e.g. `| x4`, `|(4x)` */
    private val REPEAT = Regex("\\|\\s*\\(?\\s*(?:[xX]\\s*\\d+|\\d+\\s*[xX])\\s*\\)?\\s*$")

    private val DIGITS = Regex("\\d+")

    /** A chord tag, which can sit inside a line of tablature to put the chord above a note */
    private val CHORD_TAG = Regex("\\{ch:[^}]*\\}")

    /** Characters a column can be padded with */
    private const val FILLERS = "- "

    /**
     * A chord chart row: indent, chord name (or chord tag), the space after it, and the frets, either
     * separated (`8-10-10-8-8-8`, `x 3 2 0 1 0`) or one character each (`x32010`)
     */
    private val CHORD_CHART_ROW = Regex(
        "^(\\s*)(\\{ch:[^}]*\\}|[A-G][#b]?(?:maj|min|dim|aug|sus|add|m|M|\\d|[#b+()°ø])*(?:/[A-G][#b]?)?)(\\s+)" +
            "((?:\\d{1,2}|[xX])(?:(?:-| +)(?:\\d{1,2}|[xX])){3,6}|[0-9xX]{4,7})(\\s*)$"
    )

    /** A fret in a chord chart row with separators between its frets */
    private val CHART_FRET = Regex("\\d{1,2}|[xX]")

    /**
     * A chord chart row, split up so its frets and chord name can be changed
     */
    private class ChartRow(val lead: String, val indent: String, val name: String, val gap: String, val frets: String, val end: String, val trail: String)

    /**
     * One line of a stave.
     * @param lead text before the rendered line (a `[tab]` tag)
     * @param text the line as it's rendered, which is what has to stay lined up
     * @param trail text after the rendered line (a `[/tab]` tag, a `\r`)
     * @param frets the positions of the fret numbers in [text]
     * @param chords chord tags taken out of [text], with the position in [text] each one goes back in at
     */
    private class TabLine(val lead: String, val text: String, val trail: String, val frets: List<IntRange>, val chords: List<Pair<Int, String>>) {
        fun fretValues(): List<Int> = frets.map { text.substring(it).toInt() }
    }

    /**
     * @param renameChord the name of a chord chart row's chord after transposing [halfSteps]. Chord tags
     * (`{ch:G}`) are never renamed here.
     */
    fun transpose(content: String, halfSteps: Int, renameChord: (String) -> String = { it }): String {
        val semitones = ((halfSteps % 12) + 12) % 12
        if (semitones == 0) return content

        val lines = content.split('\n')
        val chartRows = lines.map(::parseChartRow).toMutableList()
        val tabLines = lines.mapIndexed { index, line -> if (chartRows[index] == null) parseLine(line) else null }.toMutableList()
        // a chord-shape-looking row next to tablature is one of its strings (`B 7-9-9-8-7-7` under `e|--7--|`)
        for (index in lines.indices) {
            if (chartRows[index] != null && (tabLines.getOrNull(index - 1) != null || tabLines.getOrNull(index + 1) != null)) {
                chartRows[index] = null
                tabLines[index] = parseLine(lines[index])
            }
        }

        val lowestFret = tabLines.filterNotNull().flatMap { it.fretValues() }.minOrNull() ?: 0
        val shift = largeShiftDown(semitones, lowestFret)

        val result = ArrayList<String>(lines.size)
        var i = 0
        while (i < lines.size) {
            val chartRow = chartRows[i]
            if (chartRow != null) {
                result.add(transposeChartRow(chartRow, semitones, renameChord))
                i++
                continue
            }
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

    /**
     * For more than six half steps up, go an octave lower than that instead when no fret would go below 0
     */
    private fun largeShiftDown(semitones: Int, lowestFret: Int): Int =
        if (semitones > 6 && lowestFret >= 12 - semitones) semitones - 12 else semitones

    /**
     * Split a line into the `[tab]` tag before it, the rendered text, and the `[/tab]` tag and `\r` after it
     */
    private fun splitTags(line: String): Triple<String, String, String> {
        var text = line
        var lead = ""
        var trail = ""
        if (text.endsWith('\r')) {
            text = text.dropLast(1)
            trail = "\r"
        }
        if (text.endsWith(TAB_CLOSE)) {
            text = text.dropLast(TAB_CLOSE.length)
            trail = TAB_CLOSE + trail
        }
        if (text.startsWith(TAB_OPEN)) {
            text = text.drop(TAB_OPEN.length)
            lead = TAB_OPEN
        }
        return Triple(lead, text, trail)
    }

    private fun parseChartRow(line: String): ChartRow? {
        val (lead, text, trail) = splitTags(line)
        val match = CHORD_CHART_ROW.matchEntire(text) ?: return null
        val (indent, name, gap, frets, end) = match.destructured
        return ChartRow(lead, indent, name, gap, frets, end, trail)
    }

    /**
     * Move a chord chart row's frets and rename its chord, keeping its frets where they were
     */
    private fun transposeChartRow(row: ChartRow, semitones: Int, renameChord: (String) -> String): String {
        val separated = row.frets.any { it == '-' || it == ' ' }
        val tokens = if (separated) CHART_FRET.findAll(row.frets).toList() else null
        val values = tokens?.map { it.value } ?: row.frets.map { it.toString() }
        val lowest = values.mapNotNull { it.toIntOrNull() }.minOrNull() ?: 0
        val shift = largeShiftDown(semitones, lowest)
        val moved = values.map { value -> value.toIntOrNull()?.plus(shift)?.toString() ?: value }

        val frets = when {
            tokens != null -> {
                // keep the separators between the frets
                val out = StringBuilder()
                var position = 0
                tokens.forEachIndexed { index, token ->
                    out.append(row.frets, position, token.range.first).append(moved[index])
                    position = token.range.last + 1
                }
                out.append(row.frets, position, row.frets.length).toString()
            }
            moved.all { it.length == 1 } -> moved.joinToString("")
            // a fret of 10 or more can't be written one character per string
            else -> moved.joinToString("-")
        }

        // a chord tag is renamed by the chord transposer afterwards, to the same name renameChord gives
        val tagged = CHORD_TAG.matchEntire(row.name)?.let { row.name.substring(4, row.name.length - 1) }
        val shownBefore = tagged ?: row.name
        val shownAfter = renameChord(shownBefore)
        val name = if (tagged != null) row.name else shownAfter
        val gap = if (row.gap.all { it == ' ' }) " ".repeat(maxOf(1, row.gap.length + shownBefore.length - shownAfter.length)) else row.gap
        return row.lead + row.indent + name + gap + frets + row.end + row.trail
    }

    private fun parseLine(line: String): TabLine? {
        val (lead, tagless, trail) = splitTags(line)
        var text = tagless

        // take out chord tags so they don't count as columns; they're put back where they were afterwards
        val chords = ArrayList<Pair<Int, String>>()
        val plain = StringBuilder()
        var copied = 0
        for (tag in CHORD_TAG.findAll(text)) {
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
     * Transpose the fret numbers in a stave, widening and padding columns so the strings stay lined up
     */
    private fun transposeStave(stave: List<TabLine>, shift: Int): List<String> {
        // columns that hold a fret number on any string, merged where they overlap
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

    /** The part of a line in a column, with its fret numbers moved by [shift] */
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
