package com.gbros.tabslite.data.tab

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/** Tests [TabFileNames] */
class TabFileNamesTest {
    @Test
    fun tabFilesAreKnownByTheirExtension() {
        for (name in listOf("Creep.txt", "Creep.CHO", "Creep.pro", "a.b.crd", "Creep.chordpro", "Creep.tab")) assertTrue(TabFileNames.isTabFile(name), name)
        for (name in listOf("Creep.pdf", "Creep.gp5", "Creep.song", "Creep", ".txt", ".hidden.cho", "")) assertFalse(TabFileNames.isTabFile(name), name)
    }

    @Test
    fun aFileNameWithASeparatorMayNameTheSongOrTheArtistFirst() {
        val expected = listOf(TabFile.Song("Creep", "Radiohead"), TabFile.Song("Radiohead", "Creep"))
        for (name in listOf("Creep - Radiohead.txt", "03 - Creep - Radiohead.cho", "3. Creep – Radiohead.txt", "Creep_-_Radiohead.txt")) {
            assertEquals(expected, TabFileNames.songsNamedBy(name), name)
        }
    }

    @Test
    fun aFileNameWithoutASeparatorIsTheSong() {
        assertEquals(listOf(TabFile.Song("99 Luftballons", null)), TabFileNames.songsNamedBy("99 Luftballons.txt"))
        assertEquals(listOf(TabFile.Song("Ob-La-Di", null)), TabFileNames.songsNamedBy("Ob-La-Di.txt"))
        assertEquals(emptyList(), TabFileNames.songsNamedBy(" .txt"))
    }

    @Test
    fun whatFileSystemsDontAllowIsReplaced() {
        assertEquals("AC_DC_ live_", TabFileNames.safeName("AC/DC: live?", "x"))
        assertEquals("Wait", TabFileNames.safeName("..Wait... ", "x"))
        assertEquals("_CON", TabFileNames.safeName("CON", "x"))
        for (name in listOf("", "  ", "...", "???")) assertEquals("x", TabFileNames.safeName(name, "x"), name)
    }

    @Test
    fun aLongNameIsCutBetweenCharacters() {
        val cut = TabFileNames.safeName("🎸".repeat(200), "x")

        assertEquals("🎸".repeat(45), cut)
        assertTrue(cut.encodeToByteArray().size <= 180)
    }

    @Test
    fun exportedNamesKeepThePlaylistsOrder() {
        assertEquals("03 - Creep - Radiohead.cho", TabFileNames.exportName(3, 12, "Creep", "Radiohead", TabFileFormat.ChordPro))
        assertEquals("003 - Creep.pdf", TabFileNames.exportName(3, 120, "Creep", "", TabFileFormat.Pdf))
        assertEquals("01 - tab.txt", TabFileNames.exportName(1, 1, "", "", TabFileFormat.PlainText))
    }

    @Test
    fun anExportedNameIsReadBackAsTheSameSong() {
        val name = TabFileNames.exportName(7, 12, "Creep", "Radiohead", TabFileFormat.PlainText)

        assertEquals(TabFile.Song("Creep", "Radiohead"), TabFileNames.songsNamedBy(name).first())
    }

    @Test
    fun aTakenNameGetsTheNextFreeNumber() {
        assertEquals("Gig", TabFileNames.unusedName("Gig", listOf("Other")))
        assertEquals("Gig (3)", TabFileNames.unusedName("Gig", listOf("gig", "Gig (2)")))
    }

    @Test
    fun namesAreSortedAsPeopleDo() {
        assertEquals(listOf("1 a", "2 b", "10 c", "Abba", "beck"), listOf("beck", "10 c", "Abba", "2 b", "1 a").sortedWith(TabFileNames.NATURAL_ORDER))
    }
}
