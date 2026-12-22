package com.gbros.tabslite.scenarios

import com.gbros.tabslite.ui.common.Message
import com.gbros.tabslite.data.playlist.Playlist
import com.gbros.tabslite.data.playlist.PlaylistFileExportType
import com.gbros.tabslite.data.playlist.SelfContainedPlaylist
import com.gbros.tabslite.testing.FakeTabsBackend
import com.gbros.tabslite.testing.TestApp
import com.gbros.tabslite.testing.TestHomeScreen
import com.gbros.tabslite.utilities.ErrorReporter
import com.gbros.tabslite.utilities.ErrorReports
import com.gbros.tabslite.utilities.TabsBackend
import kotlinx.serialization.json.Json
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

/**
 * Importing a playlist backup file, and downloading the imported tabs (issue #162)
 */
@RunWith(RobolectricTestRunner::class)
class PlaylistImportTest {
    /** The freshly installed app this test runs on. */
    @get:Rule
    val app = TestApp()

    /**
     * A backup file with one playlist named [title], holding [songs], which exist online
     */
    private fun TestApp.backupOf(title: String, vararg songs: String): String {
        val entries = songs.map { song -> SelfContainedPlaylist.Entry(backend.addTab(songName = song).tabId, transpose = 0) }
        val playlist = SelfContainedPlaylist(playlistId = 1, title = title, description = "", userCreated = true, entries = entries)
        val favorites = SelfContainedPlaylist(playlistId = Playlist.FAVORITES_PLAYLIST_ID, title = "Favorites", description = "", userCreated = false, entries = emptyList())
        return Json.encodeToString(PlaylistFileExportType(playlists = listOf(favorites, playlist)))
    }

    /**
     * The songs the playlist named [title] shows. A playlist only lists the tabs that have been
     * downloaded.
     */
    private fun TestApp.songsIn(title: String): List<String> {
        val playlist = newHome().state.shown().playlists.single { it.title == title }
        return newPlaylistScreen(playlist.playlistId).state.shown().songs.map { it.tab.songName }
    }

    /** Checks that [home] still shows the import in progress. */
    private fun TestApp.assertImporting(home: TestHomeScreen) {
        val state = home.state.shown()
        assertTrue("the import should still show its progress", state.importProgress > 0f)
        assertNull("the import shouldn't have finished", state.userMessage)
    }

    @Test
    fun importingABackupDownloadsItsTabs() = app.scenario {
        val backup = backupOf("Gig", "Creep", "Wonderwall")
        val home = newHome()

        home.importPlaylists(backup)

        assertEquals(Message.PlaylistImportSuccess, home.state.shown().userMessage?.message)
        assertEquals(setOf("Creep", "Wonderwall"), songsIn("Gig").toSet())
    }

    @Test
    fun turningTheScreenOffPausesTheImportUntilTheNetworkIsBack() = app.scenario {
        val backup = backupOf("Gig", "Creep", "Wonderwall")
        val home = newHome()

        blockNetwork()  // the screen turns off, and the system blocks the app's network
        home.importPlaylists(backup)
        assertImporting(home)

        reconnect()  // the screen turns back on

        assertEquals(Message.PlaylistImportSuccess, home.state.shown().userMessage?.message)
        assertEquals(setOf("Creep", "Wonderwall"), songsIn("Gig").toSet())
    }

    @Test
    fun theImportCarriesOnWhenTheServerTakesAMomentToBeReachableAfterTheNetworkIsBack() = app.scenario {
        val backup = backupOf("Gig", "Creep", "Wonderwall")
        val home = newHome()

        blockNetwork()
        home.importPlaylists(backup)
        assertImporting(home)

        // the first download after the network is back fails, with nothing else to trigger a retry
        reconnectBeforeTheServerIsReachable(whileUnreachableMs = 1_000)

        assertEquals(Message.PlaylistImportSuccess, home.state.shown().userMessage?.message)
        assertEquals(setOf("Creep", "Wonderwall"), songsIn("Gig").toSet())
    }

    @Test
    fun anImportStopsWaitingWhenTheServerStaysUnreachableAndDownloadsTheTabsLater() = app.scenario {
        val backup = backupOf("Gig", "Creep", "Wonderwall")
        val home = newHome()

        // connected to a Wi-Fi network with no internet behind it, or cut off in the background
        // without the system saying so, until the automatic retries run out
        backend.failure = FakeTabsBackend.Failure.Offline
        home.importPlaylists(backup)

        assertEquals(Message.PlaylistImportDelayedInternetAccess, home.state.shown().userMessage?.message)
        assertEquals(emptyList<String>(), songsIn("Gig"))

        home.dismissMessage()
        backend.failure = null
        bringToForeground()

        assertEquals(setOf("Creep", "Wonderwall"), songsIn("Gig").toSet())
    }

    @Test
    fun importingWithoutInternetSaysSoAndDownloadsTheTabsOnceOnline() = app.scenario {
        val backup = backupOf("Gig", "Creep", "Wonderwall")
        val home = newHome()

        disconnect()
        home.importPlaylists(backup)

        assertEquals(Message.PlaylistImportDelayedInternetAccess, home.state.shown().userMessage?.message)
        assertEquals(emptyList<String>(), songsIn("Gig"))

        home.dismissMessage()
        reconnect()

        assertEquals(setOf("Creep", "Wonderwall"), songsIn("Gig").toSet())
        assertNull(home.state.shown().userMessage)
    }

    @Test
    fun anImportLeftRunningIsShownOnAHomeScreenOpenedLater() = app.scenario {
        val backup = backupOf("Gig", "Creep", "Wonderwall")

        blockNetwork()
        newHome().importPlaylists(backup)

        // e.g. the activity was recreated while the screen was off
        val laterHome = newHome()
        assertImporting(laterHome)

        reconnect()
        assertEquals(Message.PlaylistImportSuccess, laterHome.state.shown().userMessage?.message)
    }

    @Test
    fun tabsThatNoLongerExistDontHoldUpTheImport() = app.scenario {
        val backup = backupOf("Gig", "Creep")
        val withMissingTab = backup.replace("\"entries\":[{", "\"entries\":[{\"tabId\":\"7567-999999\",\"transpose\":0},{")
        val home = newHome()

        home.importPlaylists(withMissingTab)

        assertEquals(Message.PlaylistImportSuccess, home.state.shown().userMessage?.message)
        assertEquals(listOf("Creep"), songsIn("Gig"))
    }

    @Test
    fun aPlaylistWithATabThatCantBeDownloadedKeepsItsOrderAndIsntReportedBroken() = app.scenario {
        val warnings = mutableListOf<String>()
        ErrorReports.reporter = object : ErrorReporter {
            override fun captureException(error: Throwable, tags: Map<String, String>, extras: Map<String, String>) = Unit
            override fun captureWarning(message: String, tags: Map<String, String>, fingerprint: List<String>) {
                warnings += tags["what"].orEmpty()
            }
        }
        try {
            // the first tab no longer exists, so it's never stored
            val backup = backupOf("Gig", "Creep", "Wonderwall")
            val withMissingTab = backup.replace("\"entries\":[{", "\"entries\":[{\"tabId\":\"7567-999999\",\"transpose\":0},{")
            newHome().importPlaylists(withMissingTab)
            settle()
            val playlist = newHome().state.shown().playlists.single { it.title == "Gig" }
            newPlaylistScreen(playlist.playlistId).apply {
                val (creep, wonderwall) = state.shown().songs.map { it.entry.entryId }
                drop(wonderwall, creep, after = false)
            }
            settle()

            assertEquals(listOf("Wonderwall", "Creep"), songsIn("Gig"))
            assertEquals(emptyList<String>(), warnings)
        } finally {
            ErrorReports.reporter = ErrorReporter.None
        }
    }

    @Test
    fun tabsThatFailWhileOthersDownloadAreTriedAgain() = app.scenario {
        // more than one request's worth: the first can't reach the server, and the second can
        val songs = List(TabsBackend.MAX_TABS_PER_FETCH + 2) { "Song $it" }
        val backup = backupOf("Gig", *songs.toTypedArray())
        val home = newHome()
        backend.unreachableTabFetches = 1

        home.importPlaylists(backup)

        assertEquals(Message.PlaylistImportSuccess, home.state.shown().userMessage?.message)
        assertEquals(songs.toSet(), songsIn("Gig").toSet())
    }
}
