package com.gbros.tabslite.scenarios

import com.gbros.tabslite.data.FolderImportState
import com.gbros.tabslite.data.FolderImportState.Stage
import com.gbros.tabslite.data.FolderImporter
import com.gbros.tabslite.data.PlaylistExportFormat
import com.gbros.tabslite.data.tab.Tab
import com.gbros.tabslite.testing.TestApp
import com.gbros.tabslite.testing.TestHomeScreen
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

/** Importing a folder of tab files into a new playlist */
@RunWith(RobolectricTestRunner::class)
class FolderImportTest {
    /** The freshly installed app this test runs on. */
    @get:Rule
    val app = TestApp()

    /** Puts a folder named [folder] with [files] (name to text) on the device */
    private fun TestApp.addFolder(folder: String, vararg files: Pair<String, String>): String {
        documents.addFolder(folder)
        for ((name, text) in files) documents.add("$folder/$name", text)
        return folder
    }

    /** Picks [folder], confirms, and returns how the import went */
    private fun TestApp.importFolder(home: TestHomeScreen, folder: String): FolderImportState {
        home.pickFolderToImport(folder)
        assertEquals(Stage.Ready, home.state.shown().folderImport.stage)
        home.confirmFolderImport()
        return home.state.shown().folderImport
    }

    /** The songs of the playlist titled [title], in order */
    private fun TestApp.songsIn(title: String): List<String> {
        val playlist = newHome().state.shown().playlists.single { it.title == title }
        return newPlaylistScreen(playlist.playlistId).state.shown().songs.map { it.tab.songName }
    }

    @Test
    fun theFolderBecomesAPlaylistOfPrivateTabs() = app.scenario {
        signIn("me")
        val folder = addFolder("Campfire", "2 - Creep - Radiohead.txt" to CHORDS, "10 - Wonderwall - Oasis.txt" to CHORDS, "1 - Zombie - The Cranberries.txt" to TABLATURE)
        val home = newHome()

        val result = importFolder(home, folder)

        assertEquals(Stage.Finished, result.stage)
        assertEquals(3, result.importedCount)
        assertEquals(emptyList<String>(), result.failedFiles)
        assertEquals(listOf("Zombie", "Creep", "Wonderwall"), songsIn("Campfire"))
        val creep = backend.tabsOf("Creep").single()
        assertEquals(Tab.STATUS_PRIVATE, creep.status)
        assertEquals("Radiohead", creep.artistName)
        assertEquals("Chords", creep.type)
        assertEquals("Tabs", backend.tabsOf("Zombie").single().type)
    }

    @Test
    fun nothingIsSentBeforeTheUserConfirms() = app.scenario {
        signIn("me")
        val folder = addFolder("Campfire", "Creep - Radiohead.txt" to CHORDS, "cover.jpg" to "")
        val home = newHome()

        home.pickFolderToImport(folder)

        val found = home.state.shown().folderImport
        assertEquals(1, found.fileCount)
        assertEquals(1, found.skippedCount)
        home.closeFolderImport()
        home.confirmFolderImport()
        assertEquals(Stage.Idle, home.state.shown().folderImport.stage)
        assertFalse(backend.hasSong("Creep"))
    }

    @Test
    fun aSongInTheCatalogIsUsedWhicheverWayRoundTheFileNamesIt() = app.scenario {
        val online = backend.addTab("Creep", "Radiohead")
        signIn("me")

        importFolder(newHome(), addFolder("Gig", "Radiohead - Creep.txt" to CHORDS, "creep.cho" to "{title: CREEP}\n$CHORDS"))

        assertEquals(setOf(online.songId), backend.tabsOf("Creep").map { it.songId }.toSet())
        assertEquals(3, backend.tabsOf("Creep").size)
        assertFalse(backend.hasSong("Radiohead"))
    }

    @Test
    fun versionsOfANewSongShareIt() = app.scenario {
        signIn("me")

        importFolder(newHome(), addFolder("Gig", "Tune.txt" to CHORDS, "Tune.cho" to CHORDS))

        val tabs = backend.tabsOf("Tune")
        assertEquals(2, tabs.size)
        assertEquals(1, tabs.map { it.songId }.toSet().size)
        assertEquals(FolderImporter.UNKNOWN_ARTIST, tabs.first().artistName)
    }

    @Test
    fun subfoldersAreIncludedAfterTheFolderItself() = app.scenario {
        signIn("me")
        val folder = addFolder("Gig", "Zombie.txt" to CHORDS)
        addFolder("Gig/Encore", "Creep.txt" to CHORDS)
        addFolder("Gig/.trash", "Deleted.txt" to CHORDS)

        importFolder(newHome(), folder)

        assertEquals(listOf("Zombie", "Creep"), songsIn("Gig"))
        assertFalse(backend.hasSong("Deleted"))
    }

    @Test
    fun filesThatArentTabsAreSkippedAndUnreadableOnesListed() = app.scenario {
        signIn("me")
        val folder = addFolder(
            "Gig", "Creep.txt" to CHORDS, "readme.txt" to "Songs for Friday", "binary.txt" to "a\u0000b", "empty.txt" to " \n", "huge.txt" to CHORDS.repeat(30_000), "score.pdf" to "%PDF",
        )

        val result = importFolder(newHome(), folder)

        assertEquals(1, result.importedCount)
        assertEquals(2, result.skippedCount)  // the PDF and the readme
        assertEquals(listOf("binary.txt", "empty.txt", "huge.txt"), result.failedFiles)
        assertEquals(0, result.notReadCount)
        assertEquals(listOf("Creep"), songsIn("Gig"))
    }

    @Test
    fun aFolderWithoutTabsMakesNoPlaylist() = app.scenario {
        signIn("me")
        val home = newHome()

        home.pickFolderToImport(addFolder("Photos", "a.jpg" to ""))

        assertEquals(0, home.state.shown().folderImport.fileCount)
        home.confirmFolderImport()
        assertEquals(Stage.Ready, home.state.shown().folderImport.stage)
        assertEquals(emptyList<String>(), home.state.shown().playlists.map { it.title })
    }

    @Test
    fun aFolderThatCantBeReadSaysSo() = app.scenario {
        signIn("me")
        val home = newHome()
        documents.lockedFolders += "Gig"

        home.pickFolderToImport(addFolder("Gig", "Creep.txt" to CHORDS))

        assertEquals(Stage.Unreadable, home.state.shown().folderImport.stage)
    }

    @Test
    fun aPlaylistWithTheFoldersNameIsLeftAlone() = app.scenario {
        signIn("me")
        val home = newHome()
        home.createPlaylist("Gig")
        settle()

        val result = importFolder(home, addFolder("Gig", "Creep.txt" to CHORDS))

        assertEquals("Gig (2)", result.name)
        assertEquals(emptyList<String>(), songsIn("Gig"))
        assertEquals(listOf("Creep"), songsIn("Gig (2)"))
    }

    @Test
    fun stoppingKeepsWhatIsImported() = app.scenario {
        signIn("me")
        val home = newHome()
        documents.onRead = { if (it.endsWith("2.txt")) home.stopFolderImport() }

        val result = importFolder(home, addFolder("Gig", "1.txt" to CHORDS, "2.txt" to CHORDS, "3.txt" to CHORDS))

        assertEquals(Stage.Finished, result.stage)
        assertTrue(result.isCancelled)
        assertEquals(2, result.importedCount)
        assertEquals(1, result.notReadCount)
        assertEquals(2, songsIn("Gig").size)
    }

    @Test
    fun signingOutEndsTheImport() = app.scenario {
        signIn("me")
        documents.onRead = { signIn(null) }

        val result = importFolder(newHome(), addFolder("Gig", "1.txt" to CHORDS, "2.txt" to CHORDS))

        assertEquals(Stage.Finished, result.stage)
        assertTrue(result.importedCount <= 1)
        assertEquals(1, result.notReadCount)
    }

    @Test
    fun withoutInternetTheImportEndsAndLeavesNoPlaylist() = app.scenario {
        signIn("me")
        val home = newHome()
        home.pickFolderToImport(addFolder("Gig", "1.txt" to CHORDS, "2.txt" to CHORDS))
        settle()
        disconnect()

        home.confirmFolderImport()

        val result = home.state.shown().folderImport
        assertEquals(Stage.Finished, result.stage)
        assertTrue(result.isOffline)
        assertEquals(0, result.importedCount)
        assertNull(result.playlistId)
        assertEquals(emptyList<String>(), home.state.shown().playlists.map { it.title })
    }

    @Test
    fun signedOutNothingIsImported() = app.scenario {
        val home = newHome()
        home.pickFolderToImport(addFolder("Gig", "Creep.txt" to CHORDS))
        settle()

        home.confirmFolderImport()

        assertFalse(home.state.shown().isSignedIn)
        assertEquals(Stage.Ready, home.state.shown().folderImport.stage)
        assertFalse(backend.hasSong("Creep"))
    }

    @Test
    fun anExportedPlaylistCanBeImportedAgain() = app.scenario {
        signIn("me")
        val home = newHome()
        val first = importFolder(home, addFolder("Gig", "1 - Zombie - The Cranberries.txt" to CHORDS, "2 - Creep - Radiohead.txt" to CHORDS))
        home.closeFolderImport()
        newPlaylistScreen(first.playlistId!!).export(PlaylistExportFormat.ChordPro, "Out")
        settle()

        importFolder(home, "Out/Gig")

        assertEquals(listOf("Zombie", "Creep"), songsIn("Gig (2)"))
        assertEquals(1, backend.tabsOf("Creep").map { it.songId }.toSet().size)
    }

    private companion object {
        /** A plain text tab with chords */
        const val CHORDS = "Am      G\nSome lyrics\n"

        /** A plain text tab with tablature */
        const val TABLATURE = "e|---0---3---|\nB|---1---0---|\nG|---0---0---|\nD|---2---0---|\nA|---3---2---|\nE|-------3---|\n"
    }
}
