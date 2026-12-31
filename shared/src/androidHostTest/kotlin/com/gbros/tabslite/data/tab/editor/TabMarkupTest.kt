package com.gbros.tabslite.data.tab.editor

import com.gbros.tabslite.data.tab.TabContent
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/** Tests of [TabMarkup]'s parsing and serializing, checked against what [TabContent] renders */
class TabMarkupTest {

    /** Markup mixing inline chords, a section header, lyrics with chords in `[tab]` blocks and tablature */
    private val sample = """
        Intro: {ch:Bb}-{ch:F}-{ch:Gm}-{ch:F}

        [Chorus]
        [tab]      {ch:Bb}Even if the {ch:F}sun refused to shine
        Even if we {ch:Gm}lived in different {ch:F}times[/tab]
        [tab]{ch:C}{ch:G}Two chords at once and one at the end{ch:Am}[/tab]
        [tab]e|-----0-----|
        B|---1---1---|[/tab]
        Outro: {ch:C}
    """.trimIndent()

    /** Lines rather than blocks, since [TabMarkup.serialize] gives each lyric line its own `[tab]` block */
    private fun rendered(content: String): List<RenderedLine> {
        return TabContent(content.replace("\r\n", "\n")).contentBlocks.flatMap { block ->
            var lineStart = 0
            block.content.text.split('\n').map { line ->
                val chords = block.content.chordsOverlapping(lineStart, lineStart + line.length)
                    .filter { it.start >= lineStart }
                    .map { (if (it.inline) "{il}" else "") + it.chord to it.start - lineStart }
                val gapBefore = block.spaceBefore && lineStart == 0
                lineStart += line.length + 1
                RenderedLine(line, block.tab, chords, gapBefore)
            }
        }
    }

    /**
     * A line [TabContent] renders: its text, whether it's in a `[tab]` block, its chords
     * with their offsets in the line (inline ones prefixed `{il}`), and whether there's a gap above it
     */
    private data class RenderedLine(val text: String, val tab: Boolean, val chords: List<Pair<String, Int>>, val gapBefore: Boolean) {
        /** A lyric line that shared a block loses its indent when it gets its own, as there's nothing left to line it up with; tablature keeps it */
        fun withoutLyricIndent(): RenderedLine {
            if (TabMarkup.isTablatureLine(text)) return this
            val indent = text.length - text.trimStart().length
            return copy(text = text.drop(indent), chords = chords.map { (name, start) -> name to start - indent })
        }
    }

    /** The text and monospace flag of each block [TabContent] makes of [content] */
    private fun monospaceBlocks(content: String): List<Pair<String, Boolean>> {
        return TabContent(content).contentBlocks.map { it.content.text to it.monospace }
    }

    /** Asserts that [content] renders the same once serialized (lyric indents aside), and that serializing it again changes nothing */
    private fun assertRoundTripRendersSame(content: String) {
        val serialized = TabMarkup.serialize(TabMarkup.parse(content))
        assertEquals(rendered(content).map { it.withoutLyricIndent() }, rendered(serialized).map { it.withoutLyricIndent() })
        assertEquals(serialized, TabMarkup.serialize(TabMarkup.parse(serialized)))
    }

    @Test
    fun roundTripSampleRendersSame() {
        assertRoundTripRendersSame(sample)
    }

    @Test
    fun roundTripFullTabRendersSame() {
        val json = File("src/androidHostTest/resources/EvenIfFullTab.json").readText()
        val content = findContent(Json.parseToJsonElement(json)) ?: error("no content in the sample")
        // the sample uses the legacy [ch] syntax; convert it to the syntax the app stores and renders
        val converted = content.replace(Regex("\\[ch](.*?)\\[/ch]"), "{ch:$1}")
        assertTrue(converted.contains("{ch:"))
        assertRoundTripRendersSame(converted)
    }

    @Test
    fun roundTripEdgeCases() {
        assertRoundTripRendersSame("")
        assertRoundTripRendersSame("no chords at all")
        assertRoundTripRendersSame("[tab][/tab]")
        assertRoundTripRendersSame("[tab]unclosed {ch:C chord[/tab]")
        assertRoundTripRendersSame("[tab]a[/tab]\r\n\r\n[tab]b[/tab]")
        assertRoundTripRendersSame("[tab]unterminated tab block")
    }

    @Test
    fun afterEditingChordsStillShowAboveTheLetterTheyWereTypedBefore() {
        val serialized = TabMarkup.serialize(TabMarkup.parse("[tab]{ch:C}Hello {ch:G}world{ch:Am}[/tab]"))
        // compare the visible text: the screen may pad a space so the last chord has a letter to sit over
        val shown = rendered(serialized).map { Triple(it.text.trimEnd(), it.tab, it.chords) }
        assertEquals(listOf(Triple("Hello world", true, listOf("C" to 0, "G" to 6, "Am" to 11))), shown)
    }

    @Test
    fun tablatureAndBrokenChordMarkupSurviveEditingExactlyAsTyped() {
        val lines = rendered(TabMarkup.serialize(TabMarkup.parse("[tab]e|--0--|\n{ch:C oops\nlyrics[/tab]")))
        assertEquals(listOf("e|--0--|", "{ch:C oops", "lyrics"), lines.map { it.text }.filter { it.isNotEmpty() })
        assertTrue(lines.all { it.chords.isEmpty() })
    }

    @Test
    fun chordsPastEndArePadded() {
        val doc = TabDocument(listOf(EditorBlock(true, listOf(ChordLine("ab", listOf(PlacedChord(5, "G")))))))
        assertEquals("[tab]ab   {ch:G}[/tab]", TabMarkup.serialize(doc))
    }

    @Test
    fun sameOffsetChordsKeepOrder() {
        val doc = TabDocument(listOf(EditorBlock(true, listOf(ChordLine("x", listOf(PlacedChord(0, "C"), PlacedChord(0, "G")))))))
        assertEquals("[tab]{ch:C}{ch:G}x[/tab]", TabMarkup.serialize(doc))
    }

    @Test
    fun lyricLinesGetTheirOwnTabBlock() {
        val doc = TabMarkup.parse("[tab]{ch:Bb}Even if the {ch:F}sun refused to shine\nEven if we {ch:Gm}lived[/tab]")
        assertEquals(
            "[tab]{ch:Bb}Even if the {ch:F}sun refused to shine[/tab]\n[tab]Even if we {ch:Gm}lived[/tab]",
            TabMarkup.serialize(doc)
        )
    }

    @Test
    fun blankLineBetweenLyricLinesIsKeptAsAGap() {
        val doc = TabMarkup.parse("[tab]{ch:Bb}Even if the {ch:F}sun refused to shine\n\n\nEven if we {ch:Gm}lived[/tab]")
        assertEquals(
            "[tab]{ch:Bb}Even if the {ch:F}sun refused to shine[/tab]\n\n[tab]Even if we {ch:Gm}lived[/tab]",
            TabMarkup.serialize(doc)
        )
    }

    @Test
    fun versesSeparatedByBlankLinesSurviveEditing() {
        // from issue #181: a hymn without [Verse] headings, whose verses are only separated by a blank line
        val content = "Words by someone\r\n\r\n[tab]{ch:A}Rock of Ages,[/tab]\r\n[tab]let me {ch:E}hide[/tab]\r\n\r\n[tab]{ch:A}Not the labors[/tab]\r\n\r\nOutro"
        val serialized = TabMarkup.serialize(TabMarkup.parse(content))
        assertEquals(
            "Words by someone\n\n[tab]{ch:A}Rock of Ages,[/tab]\n[tab]let me {ch:E}hide[/tab]\n\n[tab]{ch:A}Not the labors[/tab]\n\nOutro",
            serialized
        )
        assertRoundTripRendersSame(content)
    }

    @Test
    fun blankLinesAtTheStartAndEndAreDropped() {
        assertEquals("[tab]a[/tab]", TabMarkup.serialize(TabMarkup.parse("\n\n[tab]a[/tab]\n\n")))
        val doc = TabDocument(listOf(EditorBlock(true, listOf(ChordLine(""), ChordLine("a"), ChordLine("")))))
        assertEquals("[tab]a[/tab]", TabMarkup.serialize(doc))
    }

    @Test
    fun chordLineStaysWithTheLyricsBelowIt() {
        val content = "[tab]{ch:Bb}       {ch:F}\nEven if the sun refused to shine\nEven if we lived[/tab]"
        val serialized = TabMarkup.serialize(TabMarkup.parse(content))
        assertEquals(
            "[tab]{ch:Bb}       {ch:F}\nEven if the sun refused to shine[/tab]\n[tab]Even if we lived[/tab]",
            serialized
        )
        assertEquals(listOf(true, false), monospaceBlocks(serialized).map { it.second })
    }

    @Test
    fun tablatureStaysInOneMonospaceBlock() {
        val content = "[tab][Solo]\ne|-----0-----|\nB|---1---1---|\n\ne|-----3-----|\nB|-----3-----|\nlyrics {ch:C}after[/tab]"
        val serialized = TabMarkup.serialize(TabMarkup.parse(content))
        assertEquals(
            "[tab][Solo][/tab]\n[tab]e|-----0-----|\nB|---1---1---|\n\ne|-----3-----|\nB|-----3-----|[/tab]\n[tab]lyrics {ch:C}after[/tab]",
            serialized
        )
        assertEquals(
            listOf(
                "[Solo]" to false,
                "e|-----0-----|\nB|---1---1---|\n\ne|-----3-----|\nB|-----3-----|" to true,
                "lyrics after" to false,
            ),
            monospaceBlocks(serialized)
        )
    }

    @Test
    fun emptyDocumentSerializesToEmpty() {
        assertEquals("", TabMarkup.serialize(TabDocument.empty()))
        assertEquals(TabDocument.empty(), TabMarkup.parse("   "))
    }

    @Test
    fun sectionHeaderDetection() {
        assertTrue(ChordLine("[Chorus]").isSectionHeader)
        assertTrue(!ChordLine("Chorus").isSectionHeader)
        assertTrue(!ChordLine("[Chorus]", listOf(PlacedChord(0, "C"))).isSectionHeader)
    }

    /** The first string `content` field in [element], searched depth first, or null if there's none */
    private fun findContent(element: JsonElement): String? {
        when (element) {
            is JsonObject -> for ((key, value) in element) {
                if (key == "content" && value is JsonPrimitive && value.isString) return value.content
                findContent(value)?.let { return it }
            }
            is JsonArray -> element.forEach { child -> findContent(child)?.let { return it } }
            else -> {}
        }
        return null
    }
}
