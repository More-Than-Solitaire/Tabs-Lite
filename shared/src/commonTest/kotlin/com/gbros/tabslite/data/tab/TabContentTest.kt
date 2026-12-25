package com.gbros.tabslite.data.tab

import com.gbros.tabslite.data.chord.ChordCustomization
import com.gbros.tabslite.data.chord.ChordNotation
import com.gbros.tabslite.data.chord.ChordProfile
import kotlin.test.assertEquals
import kotlin.test.Test

/** Tests of the blocks [TabContent] splits content into */
class TabContentTest {
    /** The text, `[tab]` flag and monospace flag of each block [TabContent] makes of [content] */
    private fun blocks(content: String): List<Triple<String, Boolean, Boolean>> {
        return TabContent(content).contentBlocks.map { Triple(it.content.text, it.tab, it.monospace) }
    }

    @Test
    fun multiLineTabBlockIsMonospace() {
        val content = "[Solo]\n[tab]e|--------3-0----|\nB|-1-0-1---------|[/tab]"
        assertEquals(
            listOf(
                Triple("[Solo]", false, false),
                Triple("e|--------3-0----|\nB|-1-0-1---------|", true, true),
            ),
            blocks(content)
        )
    }

    @Test
    fun windowsLineEndingsCountAsMultipleLines() {
        val content = "[tab]G     3-5-5-4-3-3\r\nB     7-9-9-8-7-7[/tab]"
        assertEquals(true, blocks(content).single().third)
    }

    @Test
    fun singleLineTabBlockKeepsChosenFont() {
        val content = "[tab]We're just {ch:Am/E}two lost souls[/tab]\n[tab]  {ch:G}year after year[/tab]"
        assertEquals(listOf(false, false), blocks(content).map { it.third })
    }

    @Test
    fun surroundingLineBreaksDoNotMakeABlockMonospace() {
        val content = "[tab]\n\nThe same old {ch:Am}fears\n\n[/tab]"
        assertEquals(false, blocks(content).single().third)
    }

    /** The text of each block [TabContent] makes of [content], and whether it has space before it */
    private fun paragraphs(content: String): List<Pair<String, Boolean>> {
        return TabContent(content).contentBlocks.map { it.content.text to it.spaceBefore }
    }

    @Test
    fun blankLineBetweenTabLinesStartsANewVerse() {
        // from issue #181: a hymn whose verses are only separated by blank lines
        val content = "[tab]{ch:A}Rock of Ages,[/tab]\r\n[tab]let me hide my{ch:E}self[/tab]\r\n\r\n[tab]{ch:A}Not the labors[/tab]\r\n[tab]can fulfill[/tab]"
        assertEquals(
            listOf(false, false, true, false),
            paragraphs(content).map { it.second }
        )
    }

    @Test
    fun blankLineAroundTextIsKept() {
        val content = "[tab]last line[/tab]\n\nOutro text\n\n[tab]next line[/tab]\n[tab]another[/tab]"
        assertEquals(
            listOf("last line" to false, "Outro text" to true, "next line" to true, "another" to false),
            paragraphs(content)
        )
    }

    @Test
    fun leadingBlankLinesDoNotAddAGapAtTheTop() {
        assertEquals(listOf("first" to false), paragraphs("\n\n  \n[tab]first[/tab]"))
    }

    @Test
    fun emptyTabBlockKeepsTheBlankLineAroundIt() {
        assertEquals(listOf("one" to false, "two" to true), paragraphs("[tab]one[/tab]\n\n[tab][/tab]\n[tab]two[/tab]"))
    }

    @Test
    fun textOutsideTabBlocksIsNeverMonospace() {
        val content = "e|-----0-----|\nB|-----1-----|"
        assertEquals(listOf(Triple(content, false, false)), blocks(content))
    }

    @Test
    fun inlineChordsKeepRoomForTheNameAsShownButStayEnglish() {
        val block = TabContent("Intro: {ch:G} {ch:Bb}", ChordNotation.Solfege).contentBlocks.single().content
        assertEquals("Intro: Sol   Sib  ", block.text)
        assertEquals(listOf("G" to true, "Bb" to true), block.chords.map { it.chord to it.inline })
    }

    @Test
    fun chordsWithNoLetterOfTheirOwnSitOnSpacesThatDontBreak() {
        // a line can't wrap between the word and the chords after it, which would leave them hanging off its end
        val block = TabContent("[tab]out of {ch:B7}sight{ch:E7}{ch:A7}[/tab]").contentBlocks.single().content
        val nbsp = TabContent.CHORD_PLACEHOLDER
        assertEquals("out of sight$nbsp$nbsp", block.text)
        assertEquals(listOf(7, 12, 13), block.chords.map { it.start })
    }

    /** The text and URL of each link in [content] */
    private fun links(content: String): List<Pair<String, String>> {
        val block = TabContent(content).contentBlocks.single().content
        return block.links.map { block.text.substring(it.start, it.end) to it.url }
    }

    @Test
    fun aLinkEndsBeforeThePunctuationAroundIt() {
        assertEquals(listOf("https://example.com/a" to "https://example.com/a"), links("Watch https://example.com/a."))
        assertEquals(listOf("www.example.com/a" to "https://www.example.com/a"), links("Lesson (www.example.com/a), then play"))
        assertEquals(listOf("https://example.com/a" to "https://example.com/a"), links("[https://example.com/a]!"))
    }

    @Test
    fun aLinkKeepsPunctuationAndBracketsOfItsOwn() {
        val wiki = "https://en.wikipedia.org/wiki/Creep_(song)"
        assertEquals(listOf(wiki to wiki), links("See $wiki"))
        assertEquals(listOf(wiki to wiki), links("(see $wiki)."))
        assertEquals(listOf("https://example.com/watch?v=a.b&t=1" to "https://example.com/watch?v=a.b&t=1"), links("https://example.com/watch?v=a.b&t=1"))
    }
}

/** Tests of [TabContent.transpose] */
class TabContentTransposeTest {
    @Test
    fun chordsMoveUpByHalfSteps() {
        assertEquals("{ch:D} {ch:Bm} {ch:A/C#}", TabContent.transpose("{ch:C} {ch:Am} {ch:G/B}", 2, useFlats = false))
    }

    @Test
    fun chordsMoveDown() {
        assertEquals("{ch:B}", TabContent.transpose("{ch:C}", -1, useFlats = false))
    }

    @Test
    fun accidentalsFollowTheSetting() {
        assertEquals("{ch:Bb}", TabContent.transpose("{ch:A}", 1, useFlats = true))
        assertEquals("{ch:A#}", TabContent.transpose("{ch:A}", 1, useFlats = false))
    }

    @Test
    fun noTranspositionStillWritesChordsWithTheChosenAccidentals() {
        assertEquals("{ch:Bb7}", TabContent.transpose("{ch:A#7}", 0, useFlats = true))
    }

    @Test
    fun textAroundChordsIsUnchanged() {
        assertEquals("[Verse]\n{ch:D}Today is {ch:E}gonna be", TabContent.transpose("[Verse]\n{ch:C}Today is {ch:D}gonna be", 2, useFlats = false))
    }
}

/** Tests of [TabContent.simplify] */
class TabContentSimplifyTest {
    /** The level 0 profile, which keeps only major chords */
    private val majorsOnly = ChordProfile.forLevel(0)

    @Test
    fun chordsBecomeSimpler() {
        assertEquals("{ch:D}Today is {ch:Am}gonna be", TabContent.simplify("{ch:D7/G}Today is {ch:Am7}gonna be", ChordProfile.forLevel(1)).text)
    }

    @Test
    fun aChordThatRepeatsTheOneBeforeItIsRemoved() {
        assertEquals("[tab]{ch:A}   Hello world[/tab]", TabContent.simplify("[tab]{ch:A}   {ch:Am}Hello world[/tab]", majorsOnly).text)
    }

    @Test
    fun onlyRepeatsNextToEachOtherAreRemoved() {
        assertEquals("{ch:A} {ch:D} {ch:A}", TabContent.simplify("{ch:A} {ch:D} {ch:Am}", majorsOnly).text)
    }

    @Test
    fun repeatsOnDifferentLinesAreKept() {
        assertEquals("{ch:A}one\n{ch:A}two", TabContent.simplify("{ch:A}one\n{ch:Am}two", majorsOnly).text)
    }

    @Test
    fun repeatsCanBeKept() {
        val profile = ChordCustomization(keepRepeats = true).applyTo(majorsOnly)
        assertEquals("{ch:A} {ch:A}", TabContent.simplify("{ch:A} {ch:Am}", profile).text)
    }

    @Test
    fun transposedChordsAreSimplified() {
        val transposed = TabContent.transpose("{ch:C7/E} {ch:Am7}", 2, useFlats = false)
        assertEquals("{ch:D} {ch:Bm}", TabContent.simplify(transposed, ChordProfile.forLevel(1)).text)
    }

    @Test
    fun simplifiedChordsRememberTheOneTheTabHas() {
        val simplified = TabContent.simplify("{ch:C} {ch:Am7}\n[tab]{ch:A}   {ch:Am}Hello {ch:D/F#}world[/tab]", majorsOnly)
        val chords = TabContent(simplified.text, originals = simplified.originals).contentBlocks.flatMap { it.content.chords }
        // the Am is gone, so the chord after it isn't given its original
        assertEquals(listOf("C" to null, "A" to "Am7", "A" to null, "D" to "D/F#"), chords.map { it.chord to it.original })
    }
}
