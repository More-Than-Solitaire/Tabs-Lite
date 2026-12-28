package com.gbros.tabslite.data.tab

import com.gbros.tabslite.data.chord.ChordNotation
import kotlin.math.max
import kotlin.math.min

/**
 * Spans are character offsets into [text] (start inclusive, end exclusive). It holds no UI types, so
 * each platform draws it its own way.
 */
data class TabText(
    /** The text the spans are offsets into */
    val text: String,
    /** The chords in the text */
    val chords: List<ChordSpan> = emptyList(),
    /** The links in the text */
    val links: List<LinkSpan> = emptyList(),
    /** The styling marks in the text */
    val marks: List<MarkSpan> = emptyList(),
) {
    /** The length of [text] */
    val length: Int get() = text.length

    /**
     * Same rules as Compose's `AnnotatedString.getStringAnnotations`: an empty range on either side
     * counts if the other contains it.
     */
    fun chordsOverlapping(start: Int, end: Int): List<ChordSpan> = chords.filter { intersects(start, end, it.start, it.end) }

    /** Builds a [TabText] by appending text, keeping each span's offsets right */
    class Builder {
        /** The text appended so far */
        private val text = StringBuilder()
        /** The chords marked so far */
        private val chords = mutableListOf<ChordSpan>()
        /** The links marked so far */
        private val links = mutableListOf<LinkSpan>()
        /** The styling marks added so far */
        private val marks = mutableListOf<MarkSpan>()

        /** The text appended so far */
        val currentText: String get() = text.toString()

        /** Appends [value] */
        fun append(value: CharSequence): Builder = apply { text.append(value) }

        /** Appends [value] */
        fun append(value: Char): Builder = apply { text.append(value) }

        /** Appends [value], with its spans moved to where it lands */
        fun append(value: TabText): Builder = apply {
            val offset = text.length
            text.append(value.text)
            value.chords.mapTo(chords) { it.copy(start = it.start + offset, end = it.end + offset) }
            value.links.mapTo(links) { it.copy(start = it.start + offset, end = it.end + offset) }
            value.marks.mapTo(marks) { it.copy(start = it.start + offset, end = it.end + offset) }
        }

        /** Marks the text [content] appends as [chord], shown in place of [original] unless that's null */
        fun chord(chord: String, inline: Boolean, original: String? = null, content: Builder.() -> Unit): Builder = apply {
            val start = text.length
            content()
            chords.add(ChordSpan(start, text.length, chord, inline, original))
        }

        /** Appends [chord] in place, shown in place of [original] unless that's null, with room for its button showing its name in [notation] */
        fun inlineChord(chord: String, original: String?, notation: ChordNotation): Builder = chord(chord, inline = true, original) {
            // so the text around it isn't under the button; a line break after a slash would leave an empty line below it
            mark(TextMark.Hidden) { append(notation.display(chord).replace("/", "/$WORD_JOINER")) }
            append("\u00A0\u00A0") // the button's padding
        }

        /** Marks the text [content] appends with [mark] */
        fun mark(mark: TextMark, content: Builder.() -> Unit): Builder = apply {
            val start = text.length
            content()
            marks.add(MarkSpan(start, text.length, mark))
        }

        /** Makes the text from [start] to [end] a link to [url] */
        fun link(url: String, start: Int, end: Int): Builder = apply { links.add(LinkSpan(start, end, url)) }

        /** The [TabText] built so far */
        fun build(): TabText = TabText(text.toString(), chords.toList(), links.toList(), marks.toList())
    }

    companion object {
        /** Takes no room, and keeps the text on either side of it on one line */
        private const val WORD_JOINER = "\u2060"

        /** The [TabText] that [block] builds */
        fun build(block: Builder.() -> Unit): TabText = Builder().apply(block).build()

        /** Whether the two ranges overlap, or one is empty and inside the other */
        private fun intersects(lStart: Int, lEnd: Int, rStart: Int, rEnd: Int): Boolean =
            max(lStart, rStart) < min(lEnd, rEnd) || contains(lStart, lEnd, rStart, rEnd) || contains(rStart, rEnd, lStart, lEnd)

        /** Whether the base range contains the target one; with the same end, only if both or neither are empty */
        private fun contains(baseStart: Int, baseEnd: Int, targetStart: Int, targetEnd: Int): Boolean =
            baseStart <= targetStart && targetEnd <= baseEnd &&
                (baseEnd != targetEnd || (targetStart == targetEnd) == (baseStart == baseEnd))
    }
}

/**
 * [chord] is the English name, whatever notation it's shown in. An [inline] chord is drawn in place,
 * over its range, which holds the chord name as shown, marked [TextMark.Hidden]. [original] is the
 * chord the tab has here if [chord] is a simpler one shown in its place, otherwise null.
 */
data class ChordSpan(val start: Int, val end: Int, val chord: String, val inline: Boolean, val original: String? = null)

/** [url] always has a scheme */
data class LinkSpan(val start: Int, val end: Int, val url: String)

/** Styling for a range of a [TabText] */
data class MarkSpan(val start: Int, val end: Int, val mark: TextMark)

/** A kind of styling a [MarkSpan] gives its range */
enum class TextMark {
    /** Takes up room but isn't drawn, such as the text under an inline chord's button */
    Hidden,
}
