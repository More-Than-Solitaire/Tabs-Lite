package com.gbros.tabslite.data.playlist

import com.gbros.tabslite.data.playlist.PlaylistBackup.ReadResult
import kotlinx.serialization.json.Json
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue
import kotlin.test.Test

/** Tests of [PlaylistBackup] and the playlist export format */
class PlaylistBackupTest {

    /**
     * JSON of a backed-up playlist [id], user-created unless [id] is negative, with an entry for each
     * of [tabIds], which are written into the JSON as given (so quote them for string IDs)
     */
    private fun playlistJson(id: Int, title: String, vararg tabIds: String) =
        """{"playlistId":$id,"title":"$title","description":"","userCreated":${id >= 0},"entries":[${
            tabIds.joinToString(",") { """{"tabId":$it,"transpose":0}""" }
        }]}"""

    /** The JSON of a backup file of [playlists] */
    private fun backup(vararg playlists: String) = """{"playlists":[${playlists.joinToString(",")}]}"""

    /** Reads [content] with [PlaylistBackup.read], failing the test unless that succeeds */
    private fun success(content: String?): ReadResult.Success {
        val result = PlaylistBackup.read(content)
        assertTrue(result is ReadResult.Success, "expected Success but was $result")
        return result as ReadResult.Success
    }

    @Test
    fun theExportFormatDoesNotChange() {
        // older and newer versions of the app need to be able to read each other's backups
        val exported = Json.encodeToString(
            PlaylistFileExportType(listOf(SelfContainedPlaylist(3, "Gig", "Friday", true, listOf(SelfContainedPlaylist.Entry("7567-2", 2)))))
        )
        assertEquals(
            """{"playlists":[{"playlistId":3,"title":"Gig","description":"Friday","userCreated":true,"entries":[{"tabId":"7567-2","transpose":2}]}]}""",
            exported,
        )
    }

    @Test
    fun readsAnExport() {
        val exported = Json.encodeToString(
            PlaylistFileExportType(
                listOf(
                    SelfContainedPlaylist(-1, "Favorites", "", false, listOf(SelfContainedPlaylist.Entry("7567-1", 0))),
                    SelfContainedPlaylist(3, "Gig", "Friday", true, listOf(SelfContainedPlaylist.Entry("7567-2", 2), SelfContainedPlaylist.Entry("7567-3", 0))),
                )
            )
        )
        val result = success(exported)
        assertEquals(listOf("Favorites", "Gig"), result.playlists.map { it.title })
        assertEquals(listOf("7567-2", "7567-3"), result.playlists[1].entries.map { it.tabId })
        assertTrue(result.hasContent)
    }

    @Test
    fun readsOldExportsWithNumericTabIds() {
        val result = success(backup(playlistJson(-1, "Favorites", "123", "456")))
        assertEquals(listOf("123", "456"), result.playlists[0].entries.map { it.tabId })
    }

    @Test
    fun ignoresFieldsFromNewerVersions() {
        val newer = """{"version":5,"playlists":[{"playlistId":2,"title":"Set","description":"","userCreated":true,"color":"red",""" +
            """"entries":[{"tabId":"7567-1","transpose":0,"capo":2}]}]}"""
        assertEquals(listOf("7567-1"), success(newer).playlists[0].entries.map { it.tabId })
    }

    @Test
    fun skipsTopTabs() {
        val result = success(backup(playlistJson(Playlist.TOP_TABS_PLAYLIST_ID, "Top", "\"7567-1\""), playlistJson(4, "Mine")))
        assertEquals(listOf("Mine"), result.playlists.map { it.title })
    }

    @Test
    fun emptyFavoritesAloneIsNothingToImport() {
        assertFalse(success(backup(playlistJson(-1, "Favorites"))).hasContent)
        assertFalse(success(backup()).hasContent)
        // an empty playlist the user made still counts
        assertTrue(success(backup(playlistJson(-1, "Favorites"), playlistJson(7, "Empty"))).hasContent)
    }

    @Test
    fun emptyFile() {
        assertEquals(ReadResult.Empty, PlaylistBackup.read(null))
        assertEquals(ReadResult.Empty, PlaylistBackup.read(""))
        assertEquals(ReadResult.Empty, PlaylistBackup.read(" \n "))
    }

    @Test
    fun notABackup() {
        assertEquals(ReadResult.NotABackup, PlaylistBackup.read("hello"))
        assertEquals(ReadResult.NotABackup, PlaylistBackup.read("[1, 2]"))
        assertEquals(ReadResult.NotABackup, PlaylistBackup.read("""{"songs":[]}"""))
        assertEquals(ReadResult.NotABackup, PlaylistBackup.read("""{"playlists":"none"}"""))
    }

    @Test
    fun unreadableBackup() {
        // a required field is missing
        assertEquals(ReadResult.Unreadable, PlaylistBackup.read("""{"playlists":[{"title":"No id","entries":[]}]}"""))
        // a field has a type this version doesn't understand
        assertEquals(ReadResult.Unreadable, PlaylistBackup.read(backup(playlistJson(-1, "Favorites", """{"id":1}"""))))
    }
}
