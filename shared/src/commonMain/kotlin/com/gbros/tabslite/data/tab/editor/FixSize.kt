package com.gbros.tabslite.data.tab.editor

/**
 * Tells a suggested fix from what's really another version of the tab: moderators decline fixes that remove or rewrite
 * large parts of a tab, or change its key or arrangement. The website has the same check, in `web/src/model/fixSize.ts`.
 */
object FixSize {
    /** The share of a tab's chords, words or tablature that a fix can change before it's a big change */
    private const val BIG_SHARE = 0.3
    /** How many chords have to change for it to count, so a short tab can still be fixed */
    private const val MIN_CHORDS = 8
    /** As [MIN_CHORDS], in words */
    private const val MIN_WORDS = 20
    /** As [MIN_CHORDS], in bars of tablature, counted on each string */
    private const val MIN_BARS = 12

    /** Runs of spaces */
    private val SPACES = Regex("\\s+")
    /** What a string holds between its notes */
    private val STRING = Regex("[\\s-]+")

    /** What's played and sung in a tab, in order. Spacing, and where chords sit in their line, aren't part of it. */
    private class Music(val chords: List<String>, val words: List<String>, val bars: List<String>)

    /**
     * Whether changing a tab's content from [original] to [edited] is too big for a fix. Lines moved into [description],
     * as the rules ask for, don't count as removed.
     */
    fun isBigChange(original: String, edited: String, description: String): Boolean {
        if (original == edited) return false
        val before = musicOf(original, description)
        val after = musicOf(edited, description)
        return isBig(before.chords, after.chords, MIN_CHORDS) || isBig(before.words, after.words, MIN_WORDS) || isBig(before.bars, after.bars, MIN_BARS)
    }

    /** The words of [text], in lower case */
    private fun wordsOf(text: String): List<String> =
        text.lowercase().split { !it.isLetterOrDigit() }

    /** The parts of this between the characters that are a [separator], without empty ones */
    private fun String.split(separator: (Char) -> Boolean): List<String> = buildList {
        var start = 0
        for (i in 0..this@split.length) {
            if (i < this@split.length && !separator(this@split[i])) continue
            if (i > start) add(this@split.substring(start, i))
            start = i + 1
        }
    }

    /** The music in [content], without the lines of text that [description] has word for word */
    private fun musicOf(content: String, description: String): Music {
        val chords = mutableListOf<String>()
        val words = mutableListOf<String>()
        val bars = mutableListOf<String>()
        val described = " ${wordsOf(description).joinToString(" ")} "
        for (line in TabMarkup.parse(content).blocks.flatMap { it.lines }) {
            if (line is ChordLine) line.chords.mapTo(chords) { it.name.trim().replace(SPACES, " ") }
            if (TabMarkup.isTablatureLine(line.text)) {
                // the first part names the string
                line.text.split('|').drop(1).map { it.replace(STRING, "-") }.filterTo(bars) { bar -> bar.any { it != '-' } }
                continue
            }
            val lineWords = wordsOf(line.text)
            if (" ${lineWords.joinToString(" ")} " !in described) words += lineWords
        }
        return Music(chords, words, bars)
    }

    /** Whether at least [min] of [before], and a big share of it, changed */
    private fun isBig(before: List<String>, after: List<String>, min: Int): Boolean {
        val changed = changedCount(before, after)
        return changed >= min && changed >= before.size * BIG_SHARE
    }

    /** How many of [before] were removed or replaced, or how many were added, whichever is more */
    private fun changedCount(before: List<String>, after: List<String>): Int {
        val start = before.zip(after).takeWhile { (a, b) -> a == b }.size
        val a = before.drop(start)
        val b = after.drop(start)
        val end = a.asReversed().zip(b.asReversed()).takeWhile { (x, y) -> x == y }.size
        val removed = a.dropLast(end)
        val added = b.dropLast(end)
        // the longest run of both, in order, is what stayed
        var kept = IntArray(added.size + 1)
        for (item in removed) {
            val next = IntArray(added.size + 1)
            for (i in added.indices) next[i + 1] = if (item == added[i]) kept[i] + 1 else maxOf(kept[i + 1], next[i])
            kept = next
        }
        return maxOf(removed.size, added.size) - kept[added.size]
    }
}
