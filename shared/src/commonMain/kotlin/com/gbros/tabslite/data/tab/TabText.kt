package com.gbros.tabslite.data.tab

import kotlin.math.max
import kotlin.math.min

/**
 * Spans are character offsets into [text] (start inclusive, end exclusive). It holds no UI types, so
 * each platform draws it its own way.
 */
data class TabText(
    val text: String,
    val chords: List<ChordSpan> = emptyList(),
    val links: List<LinkSpan> = emptyList(),
    val marks: List<MarkSpan> = emptyList(),
) {
    val length: Int get() = text.length

    /**
     * Same rules as Compose's `AnnotatedString.getStringAnnotations`: an empty range on either side
     * counts if the other contains it.
     */
    fun chordsOverlapping(start: Int, end: Int): List<ChordSpan> = chords.filter { intersects(start, end, it.start, it.end) }

    class Builder {
        private val text = StringBuilder()
        private val chords = mutableListOf<ChordSpan>()
        private val links = mutableListOf<LinkSpan>()
        private val marks = mutableListOf<MarkSpan>()

        val currentText: String get() = text.toString()

        fun append(value: CharSequence): Builder = apply { text.append(value) }

        fun append(value: Char): Builder = apply { text.append(value) }

        fun append(value: TabText): Builder = apply {
            val offset = text.length
            text.append(value.text)
            value.chords.mapTo(chords) { it.copy(start = it.start + offset, end = it.end + offset) }
            value.links.mapTo(links) { it.copy(start = it.start + offset, end = it.end + offset) }
            value.marks.mapTo(marks) { it.copy(start = it.start + offset, end = it.end + offset) }
        }

        fun chord(chord: String, inline: Boolean, content: Builder.() -> Unit): Builder = apply {
            val start = text.length
            content()
            chords.add(ChordSpan(start, text.length, chord, inline))
        }

        fun mark(mark: TextMark, content: Builder.() -> Unit): Builder = apply {
            val start = text.length
            content()
            marks.add(MarkSpan(start, text.length, mark))
        }

        fun link(url: String, start: Int, end: Int): Builder = apply { links.add(LinkSpan(start, end, url)) }

        fun build(): TabText = TabText(text.toString(), chords.toList(), links.toList(), marks.toList())
    }

    companion object {
        fun build(block: Builder.() -> Unit): TabText = Builder().apply(block).build()

        private fun intersects(lStart: Int, lEnd: Int, rStart: Int, rEnd: Int): Boolean =
            max(lStart, rStart) < min(lEnd, rEnd) || contains(lStart, lEnd, rStart, rEnd) || contains(rStart, rEnd, lStart, lEnd)

        private fun contains(baseStart: Int, baseEnd: Int, targetStart: Int, targetEnd: Int): Boolean =
            baseStart <= targetStart && targetEnd <= baseEnd &&
                (baseEnd != targetEnd || (targetStart == targetEnd) == (baseStart == baseEnd))
    }
}

/**
 * [chord] is the English name, whatever notation it's shown in. An [inline] chord is drawn in place,
 * over its range, which holds the chord name as shown, marked [TextMark.Hidden].
 */
data class ChordSpan(val start: Int, val end: Int, val chord: String, val inline: Boolean)

/** [url] always has a scheme */
data class LinkSpan(val start: Int, val end: Int, val url: String)

data class MarkSpan(val start: Int, val end: Int, val mark: TextMark)

enum class TextMark {
    /** Takes up room but isn't drawn, such as the text under an inline chord's button */
    Hidden,
}
