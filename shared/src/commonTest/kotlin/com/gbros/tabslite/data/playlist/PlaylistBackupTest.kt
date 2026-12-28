package com.gbros.tabslite.data.playlist

import com.gbros.tabslite.data.playlist.PlaylistBackup.ReadResult
import kotlinx.serialization.json.Json
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue
import com.gbros.tabslite.data.search.SavedSearchBackup
import com.gbros.tabslite.data.tag.TagBackup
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
            PlaylistFileExportType(playlists = listOf(SelfContainedPlaylist(3, "Gig", "Friday", true, listOf(SelfContainedPlaylist.Entry("7567-2", 2)))))
        )
        assertEquals(
            """{"formatVersion":1,"playlists":[{"playlistId":3,"title":"Gig","description":"Friday","userCreated":true,"entries":[{"tabId":"7567-2","transpose":2}]}]}""",
            exported,
        )
    }

    @Test
    fun readsAnExport() {
        val exported = Json.encodeToString(
            PlaylistFileExportType(
                playlists = listOf(
                    SelfContainedPlaylist(-1, "Favorites", "", false, listOf(SelfContainedPlaylist.Entry("7567-1", 0))),
                    SelfContainedPlaylist(3, "Gig", "Friday", true, listOf(SelfContainedPlaylist.Entry("7567-2", 2), SelfContainedPlaylist.Entry("7567-3", 0))),
                )
            )
        )
        val result = success(exported)
        assertEquals(listOf("Favorites", "Gig"), result.playlists.map { it.title })
        assertEquals(listOf("7567-2", "7567-3"), result.playlists[1].entries.map { it.tabId })
        assertTrue(result.hasSongs)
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
    fun aFileFromANewerFormatSaysSoWhateverElseChanged() {
        assertEquals(ReadResult.NewerVersion, PlaylistBackup.read("""{"formatVersion":2,"library":{}}"""))
        assertEquals(ReadResult.NewerVersion, PlaylistBackup.read("""{"formatVersion":2,"playlists":[{"name":"Set"}]}"""))
    }

    @Test
    fun aVersionThatIsntANumberCountsAsTheFirst() {
        assertEquals(listOf("Mine"), success("""{"formatVersion":"x","playlists":[${playlistJson(4, "Mine")}]}""").playlists.map { it.title })
    }

    @Test
    fun readsSettings() {
        val result = success("""{"formatVersion":1,"playlists":[],"settings":{"theme":"dark"}}""")
        assertEquals(setOf("theme"), result.settings?.keys)
        assertFalse(result.hasSongs)
        // without its playlists, a file with a version is still a backup
        assertEquals(setOf("theme"), success("""{"formatVersion":1,"settings":{"theme":"dark"}}""").settings?.keys)
    }

    @Test
    fun aFileWithoutSettingsItKnowsHasNone() {
        assertEquals(null, success(backup(playlistJson(4, "Mine"))).settings)
        assertEquals(null, success("""{"formatVersion":1,"playlists":[],"settings":{}}""").settings)
        assertEquals(null, success("""{"formatVersion":1,"playlists":[],"settings":{"hologram":true}}""").settings)
        // broken settings don't stop the playlists
        assertEquals(listOf("Mine"), success("""{"playlists":[${playlistJson(4, "Mine")}],"settings":[1]}""").playlists.map { it.title })
    }

    @Test
    fun skipsTopTabs() {
        val result = success(backup(playlistJson(Playlist.TOP_TABS_PLAYLIST_ID, "Top", "\"7567-1\""), playlistJson(4, "Mine")))
        assertEquals(listOf("Mine"), result.playlists.map { it.title })
    }

    @Test
    fun emptyFavoritesAloneIsNothingToImport() {
        assertFalse(success(backup(playlistJson(-1, "Favorites"))).hasSongs)
        assertFalse(success(backup()).hasSongs)
        // an empty playlist the user made still counts
        assertTrue(success(backup(playlistJson(-1, "Favorites"), playlistJson(7, "Empty"))).hasSongs)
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

    @Test
    fun readsTagsAndSkipsOnesItCantRead() {
        val result = success("""{"formatVersion":1,"playlists":[],"tags":[{"name":"Campfire","color":"#F76B15","tabIds":["1","2"]},{"tabIds":["3"]},7,{"name":"Easy"}]}""")
        assertEquals(listOf(TagBackup("Campfire", "#F76B15", listOf("1", "2")), TagBackup("Easy")), result.tags)
        assertTrue(result.hasSongs)
        // files from before there were tags
        assertEquals(emptyList(), success(backup(playlistJson(7, "Empty"))).tags)
        // a section that isn't a list doesn't stop the playlists
        assertEquals(emptyList(), success("""{"formatVersion":1,"playlists":[],"tags":"none"}""").tags)
    }

    @Test
    fun readsSavedSearchesAndSkipsOnesItCantRead() {
        val result = success("""{"formatVersion":1,"playlists":[],"savedSearches":[{"name":"Mine","query":"oasis","kinds":["Chords"],"tags":["Easy"],"recent":"played"},7,{"kinds":"none"}]}""")
        assertEquals(listOf(SavedSearchBackup("Mine", "oasis", listOf("Chords"), listOf("Easy"), "played")), result.searches)
        // files from before there were saved searches
        assertEquals(emptyList(), success(backup(playlistJson(7, "Empty"))).searches)
    }
}
