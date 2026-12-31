package com.gbros.tabslite.data.tab

import com.gbros.tabslite.data.tab.editor.TabMarkup
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.Test

/** Tests of [TabFile]'s export and import */
class TabFileTest {

    /** Markup with sections, lyrics with chords, a line of only chords, and tablature */
    private val sample = """
        [Verse 1]
        [tab]      {ch:Bb}Even if the {ch:F}sun refused to shine[/tab]
        [tab]Even if we {ch:Gm}lived in different {ch:F}times[/tab]

        [Chorus]
        {ch:C}   {ch:G}

        [tab]e|-----0-----|
        B|---1---1---|[/tab]
        [tab]Outro: {ch:C}[/tab]
    """.trimIndent()

    /** [content] as [TabMarkup] writes it after parsing it */
    private fun canonical(content: String) = TabMarkup.serialize(TabMarkup.parse(content))

    @Test
    fun chordProHasHeaderSectionsInlineChordsAndTablature() {
        val expected = """
            {title: Even If}
            {artist: Someone}
            {capo: 2}

            {comment: Verse 1}
            [Bb]Even if the [F]sun refused to shine
            Even if we [Gm]lived in different [F]times

            {comment: Chorus}
            [C]   [G]

            {start_of_tab}
            e|-----0-----|
            B|---1---1---|
            {end_of_tab}
            Outro: [C]

        """.trimIndent()
        assertEquals(expected, TabFile.toChordPro(sample, "Even If", "Someone", 2))
    }

    @Test
    fun chordProLeavesOutCapoZeroAndEmptyNames() {
        assertEquals("[G]Hello\n", TabFile.toChordPro("[tab]{ch:G}Hello[/tab]", "", "", 0))
    }

    @Test
    fun chordProKeepsChordChartsLinedUpAsTablature() {
        val chart = "[tab]G     3-5-5-4-3-3\nCm    8-10-10-8-8-8[/tab]\n[Intro]"
        val chordPro = TabFile.toChordPro(chart, "", "", 0)
        assertEquals("{start_of_tab}\nG     3-5-5-4-3-3\nCm    8-10-10-8-8-8\n{end_of_tab}\n{comment: Intro}\n", chordPro)
        assertEquals(chart, TabFile.read(chordPro).content)
    }

    @Test
    fun ultimateGuitarPutsChordsAboveLyricsByColumn() {
        val expected = """
            [Verse 1]
            [tab]      [ch]Bb[/ch]          [ch]F[/ch]
                  Even if the sun refused to shine[/tab]
            [tab]           [ch]Gm[/ch]                 [ch]F[/ch]
            Even if we lived in different times[/tab]

            [Chorus]
            [ch]C[/ch]   [ch]G[/ch]

            [tab]e|-----0-----|
            B|---1---1---|[/tab]
            [tab]       [ch]C[/ch]
            Outro:[/tab]
        """.trimIndent()
        assertEquals(expected, TabFile.toUgMarkup(sample))
    }

    @Test
    fun ultimateGuitarSpacesOutChordsThatWouldTouch() {
        assertEquals("[tab][ch]C[/ch] [ch]G[/ch]\nab[/tab]", TabFile.toUgMarkup("[tab]{ch:C}a{ch:G}b[/tab]"))
    }

    @Test
    fun ultimateGuitarKeepsChordsOutsideTabBlocksInPlace() {
        assertEquals("Intro: [ch]Bb[/ch]-[ch]F[/ch]", TabFile.toUgMarkup("Intro: {ch:Bb}-{ch:F}"))
    }

    @Test
    fun plainTextIsUltimateGuitarWithoutTags() {
        val expected = """
            [Verse 1]
                  Bb          F
                  Even if the sun refused to shine
                       Gm                 F
            Even if we lived in different times

            [Chorus]
            C   G

            e|-----0-----|
            B|---1---1---|
                   C
            Outro:
        """.trimIndent()
        assertEquals(expected, TabFile.toPlainText(sample))
    }

    @Test
    fun ultimateGuitarImportMergesChordLinesIntoTheLyricsBelow() {
        val ug = "[Intro]\n[ch]C[/ch] [ch]Em[/ch]\n[tab][ch]C[/ch]                [ch]Em[/ch]\nSome words here and more words[/tab]"
        val expected = "[Intro]\n{ch:C} {ch:Em}\n[tab]{ch:C}Some words here a{ch:Em}nd more words[/tab]"
        assertEquals(ImportedTab(expected, null), TabFile.read(ug))
    }

    @Test
    fun ultimateGuitarImportPadsLyricsShorterThanTheirChords() {
        assertEquals("[tab]Hi   {ch:G}[/tab]", TabFile.read("[tab]     [ch]G[/ch]\nHi[/tab]").content)
    }

    @Test
    fun ultimateGuitarRoundTrips() {
        // the leading spaces of a [tab] block aren't shown, and the editor drops them
        assertEquals(canonical(sample), canonical(TabFile.read(TabFile.toUgMarkup(sample)).content))
    }

    @Test
    fun chordProImportReadsDirectivesSectionsAndTablature() {
        val chordPro = """
            {title: Song}
            {capo: 3}
            # a comment
            {start_of_chorus}
            [G]Hello [C]world
            {end_of_chorus}

            {c: Bridge}
            Plain lyric
            {sot}
            e|--0--|
            {eot}
        """.trimIndent()
        val expected = """
            [Chorus]
            [tab]{ch:G}Hello {ch:C}world[/tab]

            [Bridge]
            Plain lyric
            [tab]e|--0--|[/tab]
        """.trimIndent()
        assertEquals(ImportedTab(expected, 3), TabFile.read(chordPro))
    }

    @Test
    fun chordProWithoutDirectivesIsRecognizedByItsChords() {
        assertEquals("[tab]{ch:Am}Hello {ch:F}there[/tab]", TabFile.read("[Am]Hello [F]there").content)
    }

    @Test
    fun chordProKeepsBracketedWordsAsTextAndLinesOfOnlyChordsInline() {
        val chordPro = "{title: Creep}\n[Chorus] (play loud)\n[Cm](x3)\n[G] [B] [Cmaj7]"
        val expected = "[Chorus] (play loud)\n[tab]{ch:Cm}(x3)[/tab]\n{ch:G} {ch:B} {ch:Cmaj7}"
        assertEquals(expected, TabFile.read(chordPro).content)
    }

    @Test
    fun chordProChordsSpelledOutAreChords() {
        assertEquals("[tab]{ch:Cmajor}Hello {ch:Aminor}there[/tab]", TabFile.read("[Cmajor]Hello [Aminor]there").content)
        assertEquals("{ch:Aminor}", TabFile.read("{title: Creep}\n[Aminor]").content)
    }

    @Test
    fun chordProRoundTrips() {
        val imported = TabFile.read(TabFile.toChordPro(sample, "Even If", "Someone", 2))
        assertEquals(ImportedTab(canonical(sample), 2), imported)
    }

    @Test
    fun plainTextImportFindsChordLines() {
        val plain = """
            [Verse]
            Am        F
            Even if the sun
            C  G   x2
        """.trimIndent()
        val expected = "[Verse]\n[tab]{ch:Am}Even if th{ch:F}e sun[/tab]\n[tab]{ch:C}  {ch:G}   x2[/tab]"
        val imported = TabFile.read(plain)
        assertEquals(expected, imported.content)
        assertNull(imported.capo)
    }

    @Test
    fun plainTextImportKeepsLinesWithoutChords() {
        assertEquals("A day in the life\nof a song", TabFile.read("A day in the life\nof a song").content)
    }

    @Test
    fun plainTextImportKeepsAStaffInOneTabBlock() {
        val staff = "e|---0---2---|\nB|---1---3---|\nG|---0---2---|\nD|---2---0---|\nA|---3---x---|\nE|-----------|"
        assertEquals("[tab]$staff[/tab]", TabFile.read(staff).content)
    }

    @Test
    fun plainTextImportDoesNotReadStringNamesAsChords() {
        val openD = "e |---0---2---|\nB |---0---2---|\nA |---0---2---|\nF#|---0---2---|\nD |---0---2---|\nD |---0---2---|"
        assertEquals("[tab]$openD[/tab]", TabFile.read(openD).content)
        val dropD = "e|---0---|\nB|---0---|\nG|---0---|\nD|---0---|\nA|---0---|\nD|---0---|"
        assertEquals("[tab]$dropD[/tab]", TabFile.read(dropD).content)
        val spaced = "G |--3--| x2\nD |--2--| x2"
        assertEquals("[tab]$spaced[/tab]", TabFile.read(spaced).content)
    }

    @Test
    fun plainTextImportKeepsTechniquesAndTextAfterAStaff() {
        val staff = "e|--5h7p5--|\nB|--5/7\\5--|\nG|--7b9r7--|\nD|--3--| x2"
        assertEquals("[tab]$staff[/tab]", TabFile.read(staff).content)
    }

    @Test
    fun plainTextImportKeepsStavesSeparatedByABlankLineTogether() {
        val plain = "Intro\n  e|--0--|\n  B|--1--|\n\n  e|--3--|\n  B|--0--|\n\nThen sing"
        val expected = "Intro\n[tab]  e|--0--|\n  B|--1--|\n\n  e|--3--|\n  B|--0--|[/tab]\n\nThen sing"
        assertEquals(expected, TabFile.read(plain).content)
        // the first line keeps its indent, lined up with the rest
        assertEquals(expected, canonical(expected))
    }

    @Test
    fun plainTextImportPutsChordsAboveAStaffInItsFirstLine() {
        val plain = "   Am      G\ne|--0-----3--|\nB|--1-----0--|"
        assertEquals("[tab]e|-{ch:Am}-0-----3{ch:G}--|\nB|--1-----0--|[/tab]", TabFile.read(plain).content)
    }

    @Test
    fun plainTextImportTellsChordsOverLyricsFromAStaffBelowThem() {
        val plain = "   C       G\nHello darkness\ne|--0--|\nB|--1--|"
        val expected = "[tab]Hel{ch:C}lo darkn{ch:G}ess[/tab]\n[tab]e|--0--|\nB|--1--|[/tab]"
        assertEquals(expected, TabFile.read(plain).content)
    }

    @Test
    fun plainTextImportKeepsChordChartsAsChords() {
        assertEquals("[tab]{ch:C}  x32010[/tab]\n[tab]{ch:G}  320003[/tab]", TabFile.read("C  x32010\nG  320003").content)
    }

    @Test
    fun plainTextExportOfStavesImportsTheSame() {
        val content = """
            [Intro]
            [tab]e |---0---2---|
            B |---0---2---|
            A |---0---2---|
            F#|---0---2---|
            D |---0---2---|
            D |---0---2---|

            e |---3---5---|
            B |---3---5---|
            A |---3---5---|
            F#|---3---5---|
            D |---3---5---|
            D |---3---5---|[/tab]

            [tab]{ch:D}Even if the {ch:A}sun refused to shine[/tab]
        """.trimIndent()
        val imported = TabFile.read(TabFile.write(TabFileFormat.PlainText, content, "Song", "Artist", 0))
        assertEquals(canonical(content), canonical(imported.content))
    }

    @Test
    fun appMarkupIsImportedAsItIs() {
        assertEquals("[tab]{ch:G}Hi[/tab]", TabFile.read(Char(0xFEFF) + "[tab]{ch:G}Hi[/tab]\r\n").content)
    }

    @Test
    fun emptyFileIsRejected() {
        assertFailsWith<IllegalArgumentException> { TabFile.read("{title: Nothing}\n\n") }
    }

    @Test
    fun exportsAreReadableAgain() {
        for (format in TabFileFormat.entries.filter { it != TabFileFormat.Pdf }) {
            val written = TabFile.write(format, sample, "Song", "Artist", 1)
            assertFalse(TabFile.read(written).content.isBlank(), "$format export should import")
        }
    }

    @Test
    fun chordProTitleAndArtistAreTheSong() {
        assertEquals(TabFile.Song("Even If", "Someone"), TabFile.songOf(TabFile.write(TabFileFormat.ChordPro, sample, "Even If", "Someone", 0)))
        assertEquals(TabFile.Song("Wonderwall", "Oasis"), TabFile.songOf(Char(0xFEFF) + "{t: Wonderwall}\r\n{artist:Oasis}\r\n[Em]Today"))
        assertEquals(TabFile.Song("Wonderwall", null), TabFile.songOf("{title: Wonderwall}\n[Em]Today"))
    }

    @Test
    fun fileWithoutATitleHasNoSong() {
        assertNull(TabFile.songOf("{artist: Oasis}\n[Em]Today"))
        assertNull(TabFile.songOf(TabFile.write(TabFileFormat.UltimateGuitar, sample, "Even If", "Someone", 0)))
    }

    @Test
    fun theFormFollowsWhatTheContentHasMostOf() {
        assertEquals(FORM_CHORDS, TabFile.formOf("{ch:C}Some lyrics\nmore lyrics"))
        assertEquals(FORM_TABS, TabFile.formOf("Intro\ne|--0--|\nB|--1--|"))
        assertEquals(FORM_CHORDS, TabFile.formOf("e|--0--|\n{ch:C}Some lyrics\n{ch:G}more lyrics"))
        assertNull(TabFile.formOf("Songs to learn\nbefore Friday"))
    }
}
