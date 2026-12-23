package com.gbros.tabslite.data.tab.editor

import com.gbros.tabslite.data.tab.TabContent
import com.gbros.tabslite.data.tab.editor.EditorSection.Kind
import kotlin.test.assertEquals
import kotlin.test.assertTrue
import kotlin.test.Test

/** Tests of [EditorContent] */
class EditorContentTest {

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

    /** The markup [content] serializes to */
    private fun markupOf(content: EditorContent) = TabMarkup.serialize(content.toDocument())

    /** Editor content of [lines] in one `[tab]` block, with chords written as markup in the lines */
    private fun content(vararg lines: String) = EditorContent.fromMarkup("[tab]" + lines.joinToString("\n") + "[/tab]")

    /** Line [index] as a [ChordLine], throwing `ClassCastException` if it isn't one */
    private fun EditorContent.chordLine(index: Int) = lines[index].line as ChordLine

    @Test
    fun convertingToTheEditorAndBackGivesTheSameMarkup() {
        listOf(sample, "", "no chords at all", "[tab]unclosed {ch:C chord[/tab]", "[tab]a[/tab]\n\n[tab]b[/tab]").forEach { markup ->
            assertEquals(TabMarkup.serialize(TabMarkup.parse(markup)), markupOf(EditorContent.fromMarkup(markup)), markup)
        }
    }

    @Test
    fun tablatureIsItsOwnSection() {
        val sections = EditorContent.fromMarkup(sample).sections
        assertEquals(listOf(Kind.Text, Kind.Staff, Kind.Text), sections.map { it.kind })
    }

    @Test
    fun emptyLinesBetweenStavesBelongToTheStaff() {
        val content = content("e|--0--|", "B|--1--|", "", "e|--3--|", "B|--3--|")
        assertEquals(listOf(Kind.Staff, Kind.Text), content.sections.map { it.kind })
        assertEquals(EditorSection(Kind.Staff, 0, 5), content.sections.first())
    }

    @Test
    fun aChordInAStaffGetsALineOfTextBelowIt() {
        fun chordAt(content: EditorContent, line: Int): Pair<EditorContent, Int> {
            val (withLine, at) = content.withTextLineAt(DocPosition(line, 2))
            return withLine.addChord(at.line, at.column, "G") to at.line
        }
        // a line of its own, above the words that follow
        val (above, aboveAt) = chordAt(content("e|--0--|", "B|--1--|", "words"), 0)
        assertEquals("[tab]e|--0--|\nB|--1--|[/tab]\n[tab]{ch:G}\nwords[/tab]", markupOf(above))
        assertEquals(2, aboveAt)
        // or the empty line that's there already
        assertEquals("[tab]e|--0--|[/tab]\n[tab]{ch:G}\nwords[/tab]", markupOf(chordAt(content("e|--0--|", "", "words"), 0).first))
        // below a staff that ends the tab, with the cursor in it or in the empty section after it
        for (line in listOf(1, 2)) {
            val (atEnd, at) = chordAt(content("e|--0--|", "B|--1--|"), line)
            assertEquals("[tab]e|--0--|\nB|--1--|[/tab]\n[tab]{ch:G}[/tab]", markupOf(atEnd))
            assertEquals(2, at)
            assertEquals(atEnd.lines.map { it.line }, EditorContent.fromMarkup(markupOf(atEnd)).lines.map { it.line })
        }
        // text is left as it is
        val text = content("one", "two")
        assertEquals(text to DocPosition(1, 2), text.withTextLineAt(DocPosition(1, 2)))
    }

    @Test
    fun aStaffAtTheEndLeavesAnEmptySectionToTypeIn() {
        val content = content("lyrics", "e|--0--|", "B|--1--|")
        assertEquals(EditorSection(Kind.Text, 3, 3), content.sections.last())

        val typed = content.editSection(2, "and more")
        assertEquals("and more", typed.lines.last().line.text)
        assertEquals(listOf(Kind.Text, Kind.Staff, Kind.Text), typed.sections.map { it.kind })
    }

    @Test
    fun positionsAndOffsetsConvert() {
        val content = content("one", "two", "three")
        val section = content.sections.single()
        assertEquals(DocPosition(1, 2), content.positionIn(section, 6))
        assertEquals(6, content.offsetIn(section, DocPosition(1, 2)))
        assertEquals(content.textOf(section).length, content.offsetIn(section, content.positionIn(section, 100)))
    }

    @Test
    fun typingBeforeAChordMovesIt() {
        val edited = content("hello {ch:G}world").editSection(0, "hello big world")
        assertEquals(listOf(PlacedChord(10, "G")), edited.chordLine(0).chords)
    }

    @Test
    fun typingAfterAChordKeepsIt() {
        val edited = content("{ch:C}hello world").editSection(0, "hello world!")
        assertEquals(listOf(PlacedChord(0, "C")), edited.chordLine(0).chords)
    }

    @Test
    fun aChordNeverGoesInsideAnEmoji() {
        val line = content("a\uD83C\uDFB8b")
        assertEquals("[tab]a{ch:G}\uD83C\uDFB8b[/tab]", markupOf(line.addChord(0, 2, "G")))

        // it moves past the whole emoji, and back
        val right = line.addChord(0, 1, "G").moveChord(0, 0, 1)
        assertEquals(3, right.chordLine(0).chords.single().offset)
        assertEquals(1, right.moveChord(0, 0, -1).chordLine(0).chords.single().offset)
    }

    @Test
    fun typingAtTheEndPutsTheTextUnderATrailingChord() {
        val edited = content("Even if the {ch:F}").editSection(0, "Even if the s")
        assertEquals(listOf(PlacedChord(12, "F")), edited.chordLine(0).chords)
    }

    @Test
    fun deletingTheLetterUnderAChordMovesItToTheEditStart() {
        val edited = content("abc{ch:G}de{ch:D}f").editSection(0, "abf")
        assertEquals(listOf(PlacedChord(2, "G"), PlacedChord(2, "D")), edited.chordLine(0).chords)
    }

    @Test
    fun returnInTheMiddleOfALineTakesTheChordsAfterIt() {
        val edited = content("{ch:C}Today is {ch:G}gonna be").editSection(0, "Today is \ngonna be")
        assertEquals(listOf(PlacedChord(0, "C")), edited.chordLine(0).chords)
        assertEquals(listOf(PlacedChord(0, "G")), edited.chordLine(1).chords)
        assertEquals("[tab]{ch:C}Today is [/tab]\n[tab]{ch:G}gonna be[/tab]", markupOf(edited))
    }

    @Test
    fun returnAtTheEndOfALineKeepsItsChords() {
        val edited = content("{ch:C}Today{ch:G}").editSection(0, "Today\n")
        assertEquals(listOf(PlacedChord(0, "C"), PlacedChord(5, "G")), edited.chordLine(0).chords)
        assertEquals(ChordLine(""), edited.lines[1].line)
    }

    @Test
    fun returnAtTheStartOfALinePushesItsChordsDown() {
        val edited = content("{ch:C}Today").editSection(0, "\nToday")
        assertEquals(ChordLine(""), edited.lines[0].line)
        assertEquals(listOf(PlacedChord(0, "C")), edited.chordLine(1).chords)
    }

    @Test
    fun pastingSeveralLinesKeepsTheChordsAroundThem() {
        val edited = content("{ch:C}one {ch:G}two").editSection(0, "one pasted\nlines\nhere two")
        assertEquals(listOf("one pasted", "lines", "here two"), edited.lines.map { it.line.text })
        assertEquals(listOf(PlacedChord(0, "C")), edited.chordLine(0).chords)
        assertEquals(listOf(PlacedChord(5, "G")), edited.chordLine(2).chords)
    }

    @Test
    fun deletingAcrossLinesDropsTheChordsInBetween() {
        val edited = content("{ch:C}one {ch:D}x", "{ch:E}middle", "y {ch:G}two").editSection(0, "one two")
        assertEquals(listOf("one two"), edited.lines.map { it.line.text })
        assertEquals(listOf(PlacedChord(0, "C"), PlacedChord(4, "G")), edited.chordLine(0).chords)
    }

    @Test
    fun backspaceAtTheStartOfALineJoinsItToTheLineAbove() {
        val edited = content("{ch:C}one ", "{ch:G}two").editSection(0, "one two")
        assertEquals(listOf(PlacedChord(0, "C"), PlacedChord(4, "G")), edited.chordLine(0).chords)
    }

    @Test
    fun joiningAChordOnlyLineKeepsItsChords() {
        val edited = content("{ch:C}  {ch:G}", "lyrics").editSection(0, "  lyrics")
        assertEquals(listOf(PlacedChord(0, "C"), PlacedChord(2, "G")), edited.chordLine(0).chords)
    }

    @Test
    fun newLinesJoinTheBlockOfTheLineTheyWereTypedOn() {
        val content = EditorContent.fromMarkup("Intro: {ch:C}\n[tab]{ch:G}lyrics[/tab]")
        val edited = content.editSection(0, "Intro: \nnotes\nlyrics")
        assertEquals("Intro: {ch:C}\n[tab]notes[/tab]\n[tab]{ch:G}lyrics[/tab]", markupOf(edited))
    }

    @Test
    fun pastingTablatureStartsAStaff() {
        val edited = content("lyrics").editSection(0, "lyrics\ne|--0--3--|\nB|--1--0--|\nmore lyrics")
        assertEquals(listOf(Kind.Text, Kind.Staff, Kind.Text), edited.sections.map { it.kind })
        assertTrue(edited.lines[1].line is RawLine)
        // the tab screen shows the staff in one monospace block
        val blocks = TabContent(markupOf(edited)).contentBlocks
        assertEquals(listOf(false, true, false), blocks.map { it.monospace })
    }

    @Test
    fun tablatureTypedOutsideATabBlockMovesIntoOne() {
        val edited = EditorContent.fromMarkup("Intro notes").editSection(0, "Intro notes\ne|--0--|")
        assertEquals("Intro notes\n[tab]e|--0--|[/tab]", markupOf(edited))
    }

    @Test
    fun aStaffLineEditedIntoTextGoesBackToText() {
        val content = content("e|--0--|", "lyrics")
        val edited = content.editSection(0, "e is a letter")
        assertEquals(listOf(Kind.Text), edited.sections.map { it.kind })
        assertEquals(ChordLine("e is a letter"), edited.lines[0].line)
    }

    @Test
    fun insertingAStaffPutsItBelowTheLine() {
        val (inserted, cursor) = content("one", "two").insertStaff(0, TabStaff.emptyStaff(TabStaff.stringNames(listOf("E", "A", "D", "G", "B", "E"))))
        assertEquals(listOf(Kind.Text, Kind.Staff, Kind.Text), inserted.sections.map { it.kind })
        assertEquals(DocPosition(1, 0), cursor)
        assertEquals("two", inserted.lines.last().line.text)
    }

    @Test
    fun aStaffInsertedFromInsideAnotherGoesBelowAllOfIt() {
        val (inserted, cursor) = content("e|--0--|", "B|--1--|", "two").insertStaff(0, listOf("e|---|", "B|---|"))
        assertEquals(listOf("e|--0--|", "B|--1--|", "", "e|---|", "B|---|", "two"), inserted.lines.map { it.line.text })
        assertEquals(DocPosition(3, 0), cursor)
        // the two are still apart once saved and opened again
        val reopened = EditorContent.fromMarkup(TabMarkup.serialize(inserted.toDocument()))
        assertEquals(0..1, TabStaff.staffOf(reopened.lines.map { it.line.text }, 0))
    }

    @Test
    fun aStaffInsertedAboveAnotherIsKeptApartFromIt() {
        val (inserted, cursor) = content("one", "e|--0--|").insertStaff(0, listOf("e|---|", "B|---|"))
        assertEquals(listOf("one", "e|---|", "B|---|", "", "e|--0--|"), inserted.lines.map { it.line.text })
        assertEquals(DocPosition(1, 0), cursor)
    }

    @Test
    fun aHeadingInsertedFromInsideAStaffGoesBelowIt() {
        val (edited, _) = content("e|--0--|", "B|--1--|").insertSectionHeader(0, "Chorus")
        assertEquals(listOf("e|--0--|", "B|--1--|", "[Chorus]", ""), edited.lines.map { it.line.text })
    }

    @Test
    fun removedLinesGoBackWhereTheyWereAfterOtherEdits() {
        val before = content("one", "e|--0--|", "two")
        val removed = before.lines.subList(1, 2)
        val after = before.removeLines(1, 2)
        fun restored(edited: EditorContent) = edited.restoreLines(1, removed, after).first.lines.map { it.line.text }

        assertEquals(listOf("one", "e|--0--|", "two"), restored(after))
        assertEquals(listOf("one", "e|--0--|", "two", "three"), restored(content("one", "two", "three")))
        assertEquals(listOf("zero", "one", "e|--0--|", "two"), restored(content("zero", "one", "two")))
        assertEquals(listOf("e|--0--|"), restored(EditorContent(emptyList())))
    }

    @Test
    fun addMoveRenameAndRemoveAChord() {
        var content = content("abc")
        content = content.addChord(0, 1, " {G} ")
        assertEquals(listOf(PlacedChord(1, "G")), content.chordLine(0).chords)
        content = content.moveChord(0, 0, -5)
        assertEquals(listOf(PlacedChord(0, "G")), content.chordLine(0).chords)
        content = content.renameChord(0, 0, "Am")
        assertEquals(listOf(PlacedChord(0, "Am")), content.chordLine(0).chords)
        assertEquals(listOf("Am"), content.usedChords)
        content = content.removeChord(0, 0)
        assertEquals(emptyList<PlacedChord>(), content.chordLine(0).chords)
    }

    @Test
    fun movingAChordOntoAnotherPushesItAlong() {
        var content = content("abcdefg")
        for ((column, name) in listOf(1 to "A", 2 to "B", 3 to "C", 6 to "D")) content = content.addChord(0, column, name)
        content = content.moveChord(0, 0, 1)
        assertEquals(listOf(PlacedChord(2, "A"), PlacedChord(3, "B"), PlacedChord(4, "C"), PlacedChord(6, "D")), content.chordLine(0).chords)
    }

    @Test
    fun movingAChordLeftOntoAnotherPushesItLeft() {
        var content = content("abcdefg")
        for ((column, name) in listOf(1 to "A", 2 to "B", 3 to "C")) content = content.addChord(0, column, name)
        content = content.moveChord(0, 2, -1)
        assertEquals(listOf(PlacedChord(0, "A"), PlacedChord(1, "B"), PlacedChord(2, "C")), content.chordLine(0).chords)
    }

    @Test
    fun aChordCannotPushAnotherPastTheStartOfTheLine() {
        var content = content("abcdefg")
        for ((column, name) in listOf(0 to "A", 1 to "B")) content = content.addChord(0, column, name)
        val before = content.chordLine(0).chords
        content = content.moveChord(0, 1, -1)
        assertEquals(before, content.chordLine(0).chords)
    }

    @Test
    fun aChordDraggedOntoAnotherPushesItAlong() {
        var content = content("abcdefg", "hijk")
        for ((column, name) in listOf(1 to "A", 2 to "B", 3 to "C", 6 to "D")) content = content.addChord(0, column, name)
        content = content.moveChordTo(0, 3, DocPosition(0, 1))
        assertEquals(listOf(PlacedChord(1, "D"), PlacedChord(2, "A"), PlacedChord(3, "B"), PlacedChord(4, "C")), content.chordLine(0).chords)
        content = content.moveChordTo(0, 0, DocPosition(1, 9))
        assertEquals(listOf(PlacedChord(2, "A"), PlacedChord(3, "B"), PlacedChord(4, "C")), content.chordLine(0).chords)
        assertEquals(listOf(PlacedChord(9, "D")), content.chordLine(1).chords)
        assertEquals(listOf("abcdefg", "hijk"), content.lines.map { it.line.text })
    }

    @Test
    fun aChordDraggedNowhereStaysWhereItIs() {
        val content = content("abc").addChord(0, 1, "G")
        assertEquals(content, content.moveChordTo(0, 0, DocPosition(0, 1)))
        assertEquals(content, content.moveChordTo(0, 0, DocPosition(5, 0)))
        assertEquals(content, content.moveChordTo(0, 3, DocPosition(0, 0)))
    }

    @Test
    fun aHeadingOnAnEmptyLineReplacesIt() {
        val (edited, cursor) = content("one", "", "two").insertSectionHeader(1, "Chorus")
        assertEquals(listOf("one", "[Chorus]", "", "two"), edited.lines.map { it.line.text })
        assertEquals(DocPosition(2, 0), cursor)
    }

    @Test
    fun aHeadingOnALineWithTextGoesBelowIt() {
        val (edited, cursor) = content("one").insertSectionHeader(0, "Verse")
        assertEquals(listOf("one", "[Verse]", ""), edited.lines.map { it.line.text })
        assertEquals(DocPosition(2, 0), cursor)
    }

    /** A song whose second verse's heading is outside a `[tab]` block, as in most tabs */
    private val song = "[tab]{ch:C}one[/tab]\n\n[Verse 2]\n[tab]{ch:G}two[/tab]"

    /** The text of the first section */
    private val EditorContent.text get() = textOf(sections.first())

    /** Edits the first section, replacing [from] with [to] */
    private fun EditorContent.edit(from: String, to: String) = editSection(0, text.replaceFirst(from, to))

    /** The markup once "Am" is added to the second word of the line [text] */
    private fun EditorContent.withChord(text: String) = markupOf(addChord(lines.indexOfFirst { it.line.text == text }, 4, "Am"))

    @Test
    fun deletingAHeadingKeepsTheChordsAboveTheLyricUnderIt() {
        val saved = "[tab]{ch:C}one[/tab]\n\n[tab]{ch:G}two[/tab]"
        assertEquals(saved, markupOf(EditorContent.fromMarkup(song).edit("[Verse 2]\n", "")))
        assertEquals(saved, markupOf(EditorContent.fromMarkup(song).edit("[Verse 2]", "").edit("\n\ntwo", "\ntwo")))
    }

    @Test
    fun aLyricJoinedToAHeadingAndSplitAgainKeepsItsChordsAbove() {
        val edited = EditorContent.fromMarkup(song).edit("[Verse 2]\ntwo", "[Verse 2]two").edit("]two", "]\ntwo")
        assertEquals("[tab]{ch:C}one[/tab]\n\n[tab][Verse 2][/tab]\n[tab]{ch:G}two[/tab]", markupOf(edited))
    }

    @Test
    fun aLineTypedAtTheEndOfAVerseGetsItsChordsAbove() {
        val typed = EditorContent.fromMarkup(song).edit("one\n", "one\n\n").edit("one\n", "one\nnew words")
        assertEquals("[tab]{ch:C}one[/tab]\n[tab]new {ch:Am}words[/tab]\n\n[Verse 2]\n[tab]{ch:G}two[/tab]", typed.withChord("new words"))
    }

    @Test
    fun aLineTypedUnderAnInsertedHeadingGetsItsChordsAbove() {
        val (inserted, cursor) = EditorContent.fromMarkup(song).insertSectionHeader(1, "Chorus")
        val lines = inserted.lines.map { it.line.text }.toMutableList().also { it[cursor.line] = "new words" }
        assertTrue("[Chorus]\n[tab]new {ch:Am}words[/tab]\n" in inserted.editSection(0, lines.joinToString("\n")).withChord("new words"))
    }

    @Test
    fun theFirstChordOfALineGoesAboveItButChordsBetweenWordsStay() {
        assertEquals("[tab]plain {ch:G}words[/tab]", markupOf(EditorContent.fromMarkup("plain words").addChord(0, 6, "G")))
        assertEquals("Intro: {ch:C} {ch:G}", markupOf(EditorContent.fromMarkup("Intro: {ch:C} ").addChord(0, 8, "G")))
        assertEquals("Outro: {ch:C}", markupOf(EditorContent.fromMarkup("Intro: {ch:C}").edit("Intro", "Outro")))
    }

    /** Where [selected] is in the first section */
    private fun EditorContent.find(selected: String): DocSelection {
        val start = text.indexOf(selected)
        return DocSelection(positionIn(sections.first(), start), positionIn(sections.first(), start + selected.length))
    }

    /** [selected] as copied from the first section */
    private fun EditorContent.copyOf(selected: String): CopiedText = copyText(find(selected))!!

    /** Cuts [selected] from the first section */
    private fun EditorContent.cut(selected: String): EditorContent =
        editSection(0, text.replaceFirst(selected, ""), ClipState(copyOf(selected), find(selected), text.indexOf(selected)))

    /** Pastes [copied] at offset [at] of the first section */
    private fun EditorContent.paste(copied: CopiedText, at: Int): EditorContent =
        editSection(0, text.replaceRange(at, at, copied.text), ClipState(copied, DocSelection(positionIn(sections.first(), at)), at + copied.text.length))

    @Test
    fun cuttingAndPastingBringsTheChordsBack() {
        val content = EditorContent.fromMarkup(
            "[tab]a{ch:Eb}b[/tab]\n\n[Outro]\n[tab]{ch:Ab}Come, they {ch:Bbm}told me{ch:Fm}[/tab]\n[tab]{ch:Ab}Our newborn King[/tab]"
        )
        val verse = "[Outro]\nCome, they told me"
        val without = content.cut(verse)
        assertEquals("[tab]a{ch:Eb}b[/tab]\n\n[tab]{ch:Ab}Our newborn King[/tab]", markupOf(without))
        val pasted = without.paste(content.copyOf(verse), content.text.indexOf(verse))
        assertEquals(markupOf(content), markupOf(pasted))
    }

    @Test
    fun wordsCutFromALineTakeTheirChordsAlong() {
        val content = content("{ch:C}one {ch:G}two {ch:D}three")
        val without = content.cut("two ")
        assertEquals("[tab]{ch:C}one {ch:D}three[/tab]", markupOf(without))
        assertEquals("[tab]{ch:C}one {ch:D}three{ch:G}two [/tab]", markupOf(without.paste(content.copyOf("two "), 9)))
        assertEquals(markupOf(content), markupOf(without.paste(content.copyOf("two "), 4)))
    }

    @Test
    fun aVersePastedNextToOneWithTheSameWordsKeepsBothTheirChords() {
        val content = content("{ch:C}la la", "{ch:G}la {ch:D}la", "end")
        assertEquals(
            listOf("{ch:C}la la", "{ch:G}la {ch:D}la", "{ch:C}la la", "{ch:G}la {ch:D}la", "end").joinToString("\n") { "[tab]$it[/tab]" },
            markupOf(content.paste(content.copyOf("la la\nla la\n"), 0)),
        )
    }

    @Test
    fun chordsBetweenWordsArePastedBetweenThem() {
        val content = EditorContent.fromMarkup("Intro: {ch:C} {ch:G}\n[tab]{ch:D}lyrics[/tab]\n[tab]end[/tab]")
        val pasted = content.paste(content.copyOf("Intro:  \n"), content.text.indexOf("end"))
        assertEquals("Intro: {ch:C} {ch:G}\n[tab]{ch:D}lyrics[/tab]\nIntro: {ch:C} {ch:G}\n[tab]end[/tab]", markupOf(pasted))
    }

    @Test
    fun pastingOverTextReplacesItsChordsEvenAtTheEndOfTheLine() {
        val content = content("{ch:C}one {ch:G}two{ch:D}", "{ch:Am}three")
        val pasted = content.editSection(0, "three\nthree", ClipState(content.copyOf("three"), content.find("one two"), 5))
        assertEquals("[tab]{ch:Am}three[/tab]\n[tab]{ch:Am}three[/tab]", markupOf(pasted))
    }

    @Test
    fun typingTheCopiedWordOrPastingOtherTextAddsNoChords() {
        val content = content("{ch:C}the th")
        fun edited(text: String) = markupOf(content.editSection(0, text, ClipState(content.copyOf("the"), DocSelection(DocPosition(0, 6)), text.length)))
        assertEquals("[tab]{ch:C}the the[/tab]", edited("the the"))
        assertEquals("[tab]{ch:C}the thxyz[/tab]", edited("the thxyz"))
    }

    @Test
    fun textWithoutChordsNeedsNoRemembering() {
        assertEquals(null, content("{ch:C}one two").copyText(DocSelection(DocPosition(0, 4), DocPosition(0, 7))))
    }
}
