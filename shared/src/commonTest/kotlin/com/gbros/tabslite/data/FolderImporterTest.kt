package com.gbros.tabslite.data

import com.gbros.tabslite.data.tab.TabFile
import kotlin.test.Test
import kotlin.test.assertEquals

/** Tests which song [FolderImporter] takes a file to be of */
class FolderImporterTest {
    @Test
    fun theSongAFileNamesGoesBeforeItsFileName() {
        assertEquals(listOf(TabFile.Song("Creep", "Radiohead")), FolderImporter.songsOf(TabFile.Song("Creep", "Radiohead"), "Other - Song.cho"))
    }

    @Test
    fun theFileNameSaysTheArtistAFileLeavesOut() {
        assertEquals(listOf(TabFile.Song("Creep", "Radiohead")), FolderImporter.songsOf(TabFile.Song("Creep", null), "Radiohead - creep.cho"))
        assertEquals(listOf(TabFile.Song("Creep", null)), FolderImporter.songsOf(TabFile.Song("Creep", null), "other - name.cho"))
    }

    @Test
    fun theFileNameIsTheSongWhenTheFileDoesntSay() {
        assertEquals(listOf(TabFile.Song("Creep", "Radiohead"), TabFile.Song("Radiohead", "Creep")), FolderImporter.songsOf(null, "Creep - Radiohead.txt"))
    }
}
