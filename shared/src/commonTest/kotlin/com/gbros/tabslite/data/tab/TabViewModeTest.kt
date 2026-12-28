package com.gbros.tabslite.data.tab

import com.gbros.tabslite.data.chord.ChordNotation
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/** Tests of what each [TabViewMode] shows of a tab */
class TabViewModeTest {
    /** The blocks of [content] in [mode] */
    private fun shown(content: String, mode: TabViewMode): List<TabContentBlock> {
        val blocks = TabContent(content).contentBlocks
        return mode.blocks(blocks, ChordNotation.English).also {
            assertEquals(blocks.size, it.size, "every block keeps its index")
        }
    }

    /** The text of each block of [content] with something to show in [mode], with the room kept for chords' buttons as a single space */
    private fun text(content: String, mode: TabViewMode): List<String> =
        shown(content, mode).map { it.content.text.replace(Regex("[ \\u00A0]+"), " ").trim() }.filter { it.isNotEmpty() }

    @Test
    fun lyricsOnlyLeavesOutChordsAndKeepsSectionNames() {
        val content = "[Intro]\n{ch:G} {ch:D} x2\n\n[Verse 1]\n[tab]{ch:G}Paper lanterns {ch:D}on the water[/tab]\n[tab]{ch:Em}drifting slowly[/tab]"
        assertEquals(listOf("[Intro]\n\n[Verse 1]", "Paper lanterns on the water", "drifting slowly"), text(content, TabViewMode.LyricsOnly))
        assertTrue(shown(content, TabViewMode.LyricsOnly).all { it.content.chords.isEmpty() })
    }

    @Test
    fun lyricsOnlyClosesTheRoomMadeForChords() {
        assertEquals(listOf("Hold the light"), shown("[tab]{ch:C}Hold     the {ch:D}  light {ch:G}[/tab]", TabViewMode.LyricsOnly).map { it.content.text })
        assertEquals(listOf("Hold the light"), shown("Hold {ch:C} the light", TabViewMode.LyricsOnly).map { it.content.text })
    }

    @Test
    fun lyricsOnlyLeavesOutTablatureButKeepsItsSection() {
        val content = "[Solo]\n[tab]e|--------3-0----|\nB|-1-0-1---------|[/tab]\n[Verse]\nThere's a kettle on the ember (x2)"
        assertEquals(listOf("[Solo]", "[Verse]\nThere's a kettle on the ember (x2)"), text(content, TabViewMode.LyricsOnly))
    }

    @Test
    fun lyricsOnlyKeepsTheGapBeforeABlockThatIsLeftOut() {
        val content = "[tab]{ch:G}Paper lanterns[/tab]\n\n[tab]{ch:G} {ch:D}[/tab]\n[tab]{ch:G}Hold the light[/tab]"
        assertEquals(listOf(false, false, true), shown(content, TabViewMode.LyricsOnly).map { it.spaceBefore })
    }

    @Test
    fun lyricsOnlyKeepsLinksOnTheirText() {
        val block = shown("[tab]{ch:G}See   www.example.com now[/tab]", TabViewMode.LyricsOnly).single().content
        val link = block.links.single()
        assertEquals("www.example.com", block.text.substring(link.start, link.end))
    }

    @Test
    fun chordMapListsEachSectionsChords() {
        val content = "[Verse 1]\n[tab]{ch:G}Paper {ch:G}lanterns {ch:D}on[/tab]\n[tab]{ch:Em}drifting {ch:C}slowly[/tab]\n[Chorus]\n[tab]{ch:C}Hold the light[/tab]"
        assertEquals(listOf("[Verse 1]\nG D · Em C", "[Chorus]\nC"), text(content, TabViewMode.ChordMap))
        assertEquals(listOf("G", "D", "Em", "C"), shown(content, TabViewMode.ChordMap).first().content.chords.map { it.chord })
    }

    @Test
    fun aSlashChordIsntSplitAcrossLines() {
        assertEquals("[Verse]\nA#/\u2060C\u00A0\u00A0 ", shown("[Verse]\n{ch:A#/C}Paper", TabViewMode.ChordMap).single().content.text)
    }

    @Test
    fun chordMapFoldsRepeatedLines() {
        val verse = "{ch:G}aa {ch:D}bb\n{ch:Em}cc {ch:C}dd\n"
        assertEquals(listOf("[Verse]\n( G D · Em C ) ×2 · G"), text("[Verse]\n$verse$verse{ch:G}end", TabViewMode.ChordMap))
        assertEquals(listOf("[Intro]\nG D ×3"), text("[Intro]\n{ch:G} {ch:D}\n{ch:G} {ch:D}\n{ch:G} {ch:D}", TabViewMode.ChordMap))
    }

    @Test
    fun chordMapNamesSectionsWithoutHeadersByTheirFirstWords() {
        val content = "{ch:Am}Under the bridge we waited for the morning train\n{ch:F}and more\n\n{ch:C}Morning came"
        assertEquals(listOf("Under the bridge we waited for…\nAm · F\n\nMorning came\nC"), shown(content, TabViewMode.ChordMap).map { block ->
            block.content.text.replace(Regex("[ \\u00A0]+"), " ").replace(" \n", "\n").trim()
        })
    }

    @Test
    fun chordMapKeepsTheNameOfASectionWithoutChords() {
        assertEquals(listOf("[Solo]", "[Verse]\nG"), text("[Solo]\n[tab]e|--------3-0----|\nB|-1-0-1---------|[/tab]\n[Verse]\n{ch:G}Paper", TabViewMode.ChordMap).flatMap { it.split("\n[").mapIndexed { i, s -> if (i == 0) s else "[$s" } })
    }

    @Test
    fun aModeWithNothingToShowIsntAvailable() {
        fun available(content: String) = TabViewMode.availableFor(TabContent(content).contentBlocks)
        assertEquals(TabViewMode.entries.toSet(), available("[tab]{ch:G}Paper lanterns[/tab]"))
        assertEquals(setOf(TabViewMode.Default, TabViewMode.ChordMap), available("[Intro]\n{ch:G} {ch:Am7} x2"))
        assertEquals(setOf(TabViewMode.Default), available("[Solo]\n[tab]e|--------3-0----|\nB|-1-0-1---------|[/tab]"))
    }

    @Test
    fun shorterViewsHaveASmallerHeightRatio() {
        val blocks = TabContent("[Verse]\n[tab]{ch:G}Paper lanterns[/tab]\n[tab]{ch:G}on the water[/tab]").contentBlocks
        assertEquals(1f, TabViewMode.heightRatio(blocks, blocks))
        val lyrics = TabViewMode.heightRatio(TabViewMode.LyricsOnly.blocks(blocks, ChordNotation.English), blocks)
        assertTrue(lyrics in 0.4f..0.9f, "was $lyrics")
    }

    @Test
    fun compactSpacingHasASmallerHeightRatioInEveryMode() {
        val blocks = TabContent("[Intro]\n{ch:G} {ch:D}\n\n[Verse]\n[tab]{ch:G}Paper lanterns[/tab]\n\n[tab]{ch:G}on the water[/tab]").contentBlocks
        for (mode in TabViewMode.entries) {
            val shown = mode.blocks(blocks, ChordNotation.English)
            val compact = TabViewMode.heightRatio(shown, blocks, compactSpacing = true)
            assertTrue(compact < TabViewMode.heightRatio(shown, blocks), "$mode was $compact")
        }
        assertTrue(TabViewMode.heightRatio(blocks, blocks, compactSpacing = true) in 0.75f..0.9f)
    }
}
