package com.gbros.tabslite.data.tab.editor

import com.gbros.tabslite.viewmodel.TabContent
import com.google.gson.JsonElement
import com.google.gson.JsonParser
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

class TabMarkupTest {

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

    /**
     * What the tab screen actually shows for some content: block text, block type and chord annotations.
     */
    private fun rendered(content: String): List<Triple<String, Boolean, List<Pair<String, Int>>>> {
        return TabContent(urlHandler = {}, content = content.replace("\r\n", "\n")).contentBlocks.map { block ->
            val chords = block.content.getStringAnnotations("chord", 0, block.content.length).map { it.item to it.start }
            Triple(block.content.text, block.tab, chords)
        }
    }

    private fun assertRoundTripRendersSame(content: String) {
        val serialized = TabMarkup.serialize(TabMarkup.parse(content))
        assertEquals(rendered(content), rendered(serialized))
        // serializing again is stable
        assertEquals(serialized, TabMarkup.serialize(TabMarkup.parse(serialized)))
    }

    @Test
    fun roundTripSampleRendersSame() {
        assertRoundTripRendersSame(sample)
    }

    @Test
    fun roundTripAssetTabRendersSame() {
        val json = File("src/main/assets/EvenIfFullTab.json").readText()
        val content = findContent(JsonParser.parseString(json)) ?: error("no content in asset")
        // the asset uses the legacy [ch] syntax; convert it to the syntax the app stores and renders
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
    fun parseExtractsChordOffsets() {
        val doc = TabMarkup.parse("[tab]{ch:C}Hello {ch:G}world{ch:Am}[/tab]")
        assertEquals(1, doc.blocks.size)
        assertTrue(doc.blocks[0].inTab)
        assertEquals(
            ChordLine("Hello world", listOf(PlacedChord(0, "C"), PlacedChord(6, "G"), PlacedChord(11, "Am"))),
            doc.blocks[0].lines[0]
        )
    }

    @Test
    fun tablatureAndMalformedLinesAreRaw() {
        val doc = TabMarkup.parse("[tab]e|--0--|\n{ch:C oops\nlyrics[/tab]")
        val lines = doc.blocks[0].lines
        assertEquals(RawLine("e|--0--|"), lines[0])
        assertEquals(RawLine("{ch:C oops"), lines[1])
        assertEquals(ChordLine("lyrics"), lines[2])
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

    private fun findContent(element: JsonElement): String? {
        when {
            element.isJsonObject -> {
                for ((key, value) in element.asJsonObject.entrySet()) {
                    if (key == "content" && value.isJsonPrimitive) return value.asString
                    findContent(value)?.let { return it }
                }
            }
            element.isJsonArray -> element.asJsonArray.forEach { child -> findContent(child)?.let { return it } }
        }
        return null
    }
}
