package com.gbros.tabslite.data.tab

/**
 * Finds guitar tablature (staff lines like `e|---12-10---|`) in tab text, so it can be rendered in a
 * monospace font even when the user has chosen the variable-width font. Tablature only lines up when
 * every character has the same width.
 *
 * Kept free of Android types so it can be unit tested.
 */
object TablatureDetector {
    /**
     * A string name at the start of a staff line, e.g. `e`, `B`, `G#` or `Bb`
     */
    private val STRING_LABEL = Regex("^[A-Ga-g][#b]?\\s*")

    /**
     * Characters that can appear in the body of a staff line: frets, bar lines and technique markers
     * (hammer-ons, pull-offs, bends, slides, vibrato, harmonics, muted notes, ...)
     */
    private const val STAFF_CHARACTERS = "-|:0123456789hpbrstxv~/\\()<>^.*=+[]' "

    /**
     * Characters that make up most of an annotation line above or below a staff, e.g. palm mute
     * markers (`PM----|`), vibrato (`~~~`) or counts placed under specific notes
     */
    private const val SPARSE_CHARACTERS = " -~."

    /**
     * The minimum number of consecutive staff lines that count as tablature. A single dashed line is
     * more likely a separator than a staff.
     */
    private const val MIN_STAFF_LINES = 2

    /**
     * Whether this line looks like one string of a tablature staff
     */
    fun isStaffLine(line: String): Boolean {
        val body = STRING_LABEL.replaceFirst(line.trim(), "")
        if (body.length < 6) return false
        if (body.any { it !in STAFF_CHARACTERS }) return false

        val dashes = body.count { it == '-' }
        val barLines = body.count { it == '|' || it == ':' }
        return dashes >= 3 && (dashes + barLines) * 2 >= body.length
    }

    /**
     * Whether this line looks like a mostly-empty annotation line that belongs to an adjacent staff
     * (and so needs the same monospace font to stay lined up with it)
     */
    private fun isAnnotationLine(line: String): Boolean {
        val trimmed = line.trimEnd()
        if (trimmed.isBlank()) return false
        return trimmed.count { it in SPARSE_CHARACTERS } * 2 >= trimmed.length
    }

    /**
     * Find the runs of lines that should be rendered as tablature.
     *
     * Each run is a group of consecutive staff lines, plus one sparse annotation line directly above
     * and below it where present. Runs separated only by blank lines are merged, so a tab made of
     * several staves stays together with its spacing.
     *
     * @param lines The lines of the content, without line breaks
     * @param canIncludeAnnotationLine Whether the annotation line at this index may be pulled into a
     * run. Used to keep lines with chords in the surrounding content.
     * @return The inclusive line index range of each run, in order
     */
    fun findTablatureRuns(lines: List<String>, canIncludeAnnotationLine: (lineIndex: Int) -> Boolean = { true }): List<IntRange> {
        // groups of consecutive staff lines
        val staffRuns = mutableListOf<IntRange>()
        var i = 0
        while (i < lines.size) {
            if (isStaffLine(lines[i])) {
                val start = i
                while (i + 1 < lines.size && isStaffLine(lines[i + 1])) i++
                if (i - start + 1 >= MIN_STAFF_LINES) staffRuns.add(start..i)
            }
            i++
        }

        // pull in an annotation line directly above and below each staff
        val extendedRuns = staffRuns.map { run ->
            var first = run.first
            var last = run.last
            if (first > 0 && isAnnotationLine(lines[first - 1]) && canIncludeAnnotationLine(first - 1)) first--
            if (last < lines.lastIndex && isAnnotationLine(lines[last + 1]) && canIncludeAnnotationLine(last + 1)) last++
            first..last
        }

        // merge runs that overlap or are only separated by blank lines
        val mergedRuns = mutableListOf<IntRange>()
        for (run in extendedRuns) {
            val previous = mergedRuns.lastOrNull()
            if (previous != null && (previous.last + 1 until run.first).all { lines[it].isBlank() }) {
                mergedRuns[mergedRuns.lastIndex] = previous.first..maxOf(previous.last, run.last)
            } else {
                mergedRuns.add(run)
            }
        }
        return mergedRuns
    }
}
