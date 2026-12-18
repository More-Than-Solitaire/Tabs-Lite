package com.gbros.tabslite.data.chord

import com.gbros.tabslite.data.tab.TabContent
import kotlin.test.assertEquals
import kotlin.test.assertTrue
import kotlin.test.Test

/** Tests of [ChordSequence] */
class ChordSequenceTest {
    /** The chord sequence of the tab [content] */
    private fun sequence(content: String): ChordSequence =
        ChordSequence.from(TabContent(content).contentBlocks)

    @Test
    fun chordsAreInPlayingOrder() {
        val content = """
            [Intro]
            {ch:C} {ch:Em}
            [tab]{ch:Am}Hey there {ch:G}Delilah[/tab]
            [tab]What's it {ch:F}like[/tab]
        """.trimIndent()
        val events = sequence(content).events
        assertEquals(listOf("C", "Em", "Am", "G", "F"), events.map { it.name })
        assertEquals(events.indices.toList(), events.map { it.index })
    }

    @Test
    fun malformedChordsAreLeftOut() {
        // a number too long for an Int used to crash the tab screen
        val events = sequence("{ch:C} {ch:C12345678901} {ch:Cadd99999999999} {ch:G}").events
        assertEquals(listOf("C", "G"), events.map { it.name })
    }

    @Test
    fun inlineChordsLoseTheirPrefix() {
        val events = sequence("{ch:G} {ch:D/F#}").events
        assertEquals(listOf("G", "D/F#"), events.map { it.name })
    }

    @Test
    fun chordPositionsPointAtTheAnnotatedCharacter() {
        val blocks = TabContent("[Verse]\n[tab]Hey {ch:G}there[/tab]").contentBlocks
        val event = ChordSequence.from(blocks).events.single()
        assertEquals(1, event.blockIndex)
        assertEquals('t', blocks[1].content.text[event.charOffset])
    }

    @Test
    fun notesOfChords() {
        val events = sequence("{ch:Am7} {ch:G/B} {ch:Bb}").events
        assertEquals(setOf(9, 0, 4, 7), events[0].pitchClasses)
        assertEquals(9, events[0].root)
        assertEquals(null, events[0].bass)
        assertEquals(7, events[1].root)
        assertEquals(11, events[1].bass)
        assertEquals(setOf(7, 11, 2), events[1].pitchClasses)
        assertEquals(10, events[2].root)
    }

    @Test
    fun unknownChordsAreSkipped() {
        val events = sequence("{ch:C} {ch:N.C.} {ch:x} {ch:G}").events
        assertEquals(listOf("C", "G"), events.map { it.name })
        assertEquals(listOf(0, 1), events.map { it.index })
    }

    @Test
    fun sectionStartsAreTheFirstChordAfterAHeader() {
        val content = """
            [Verse 1]
            [tab]{ch:C}one {ch:G}two[/tab]
            [Chorus]
            [tab]{ch:F}three {ch:C}four[/tab]
            [Verse 2]
            [tab]{ch:C}five {ch:G}six[/tab]
            [Chorus]
            [tab]{ch:F}seven {ch:C}eight[/tab]
        """.trimIndent()
        val sequence = sequence(content)
        assertEquals(listOf(0, 2, 4, 6), sequence.sectionStarts)
        assertEquals(listOf("C", "G", "F"), sequence.distinctChords.map { it.name })
    }

    @Test
    fun headersInsideAMultiLineBlockCount() {
        // text between [tab] blocks is one block, so headers and chord lines share it
        val sequence = sequence("[Intro]\n{ch:C} {ch:G}\n\n[Outro]\n{ch:F} {ch:C}")
        assertEquals(listOf(0, 2), sequence.sectionStarts)
    }

    @Test
    fun findsTheChordBeingPlayedAtAPlaceInTheTab() {
        val sequence = sequence("[tab]one {ch:C}two {ch:G}three[/tab]\n[Outro]\n[tab]four {ch:F}five[/tab]\nthe end")
        val (c, g, f) = sequence.events
        assertEquals("C", sequence.eventAt(c.blockIndex, c.charOffset + 2)?.name)
        assertEquals("G", sequence.eventAt(g.blockIndex, g.charOffset)?.name)
        // before the line's first chord, or on a line without any: the next one
        assertEquals("C", sequence.eventAt(c.blockIndex, 0)?.name)
        assertEquals("F", sequence.eventAt(f.blockIndex - 1, 3)?.name)
        // after the last chord
        assertEquals(null, sequence.eventAt(f.blockIndex + 1, 0))
    }

    @Test
    fun emptyTab() {
        assertTrue(sequence("just some words").events.isEmpty())
    }
}
