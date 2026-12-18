package com.gbros.tabslite.data.tab

import androidx.compose.ui.text.buildAnnotatedString
import com.gbros.tabslite.data.chord.ChordNotation
import org.junit.Assert.assertEquals
import org.junit.Test

/** The plain text model [TabContent] builds: chords, links and marks as offsets into the text */
class TabTextTest {
    /** The [TabText] of [content]'s single block, with chords named in [notation] */
    private fun block(content: String, notation: ChordNotation = ChordNotation.English): TabText =
        TabContent(content, notation).contentBlocks.single().content

    @Test
    fun chordInATabBlockIsAttachedToTheNextCharacter() {
        val text = block("[tab]Hey {ch:G}there[/tab]")
        assertEquals("Hey there", text.text)
        assertEquals(listOf(ChordSpan(start = 4, end = 5, chord = "G", inline = false)), text.chords)
        assertEquals(emptyList<MarkSpan>(), text.marks)
    }

    @Test
    fun chordAtTheEndOfATabBlockSitsOnASpaceThatDoesntBreak() {
        val text = block("[tab]Hey {ch:G}[/tab]")
        assertEquals("Hey \u00A0", text.text)
        assertEquals(listOf(ChordSpan(4, 5, "G", inline = false)), text.chords)
    }

    @Test
    fun chordFollowedByAnotherChordSitsOnASpaceThatDoesntBreak() {
        val text = block("[tab]{ch:G}{ch:D}ok[/tab]")
        assertEquals("\u00A0ok", text.text)
        assertEquals(listOf(ChordSpan(0, 1, "G", false), ChordSpan(1, 2, "D", false)), text.chords)
    }

    @Test
    fun inlineChordKeepsItsShownNameHiddenUnderTheButton() {
        val text = block("Intro: {ch:G} {ch:Bb}", ChordNotation.Solfege)
        assertEquals("Intro: Sol   Sib  ", text.text)
        assertEquals(listOf(ChordSpan(7, 12, "G", inline = true), ChordSpan(13, 18, "Bb", inline = true)), text.chords)
        // the name is hidden, the non-breaking space after it is room for the button's padding
        assertEquals(listOf(MarkSpan(7, 10, TextMark.Hidden), MarkSpan(13, 16, TextMark.Hidden)), text.marks)
    }

    @Test
    fun linksAreFoundAndGetAScheme() {
        val text = block("See www.example.com/tab or https://tabslite.com.")
        assertEquals(
            listOf(LinkSpan(4, 23, "https://www.example.com/tab"), LinkSpan(27, 48, "https://tabslite.com.")),
            text.links
        )
        assertEquals("www.example.com/tab", text.text.substring(4, 23))
    }

    @Test
    fun linksCountTheRoomInlineChordsTakeUp() {
        val text = block("{ch:Am} www.example.com")
        assertEquals("Am   www.example.com", text.text)
        assertEquals(listOf(LinkSpan(5, 20, "https://www.example.com")), text.links)
    }

    @Test
    fun appendingMovesSpans() {
        val first = TabText.build { chord("C", inline = false) { append("a") } }
        val second = TabText.build {
            append("b")
            chord("D", inline = true) { mark(TextMark.Hidden) { append("D") } }
            link("https://x.com", 0, 1)
        }
        val joined = TabText.build {
            append(first)
            append("\n")
            append(second)
        }
        assertEquals("a\nbD", joined.text)
        assertEquals(listOf(ChordSpan(0, 1, "C", false), ChordSpan(3, 4, "D", true)), joined.chords)
        assertEquals(listOf(LinkSpan(2, 3, "https://x.com")), joined.links)
        assertEquals(listOf(MarkSpan(3, 4, TextMark.Hidden)), joined.marks)
    }

    @Test
    fun chordsOverlappingMatchesComposeAnnotations() {
        // a chord on a line break, on an empty line, and ordinary ones: the PDF export relies on these edge cases
        // picking the same chords as AnnotatedString.getStringAnnotations did
        val text = TabText.build {
            append("ab")
            chord("C", inline = false) { append("\n") }
            chord("D", inline = false) { append("\n") }
            append("c")
            chord("E", inline = false) { append("d") }
        }
        val annotated = buildAnnotatedString {
            append(text.text)
            text.chords.forEach { addStringAnnotation("chord", it.chord, it.start, it.end) }
        }
        for (start in 0..text.length) {
            for (end in start..text.length) {
                assertEquals(
                    "chords from $start to $end",
                    annotated.getStringAnnotations("chord", start, end).map { it.item },
                    text.chordsOverlapping(start, end).map { it.chord }
                )
            }
        }
    }
}
