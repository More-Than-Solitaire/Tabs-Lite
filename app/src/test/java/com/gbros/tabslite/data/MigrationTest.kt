package com.gbros.tabslite.data

import com.gbros.tabslite.data.note.DeviceNote
import com.gbros.tabslite.data.search.SavedSearch
import com.gbros.tabslite.data.history.Recent
import com.gbros.tabslite.data.servertypes.TabEditRequestType
import com.gbros.tabslite.data.tab.ReviewResponse
import com.gbros.tabslite.data.tab.SuggestedFix
import android.content.Context
import android.database.sqlite.SQLiteDatabase
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.gbros.tabslite.data.history.RecentTab
import com.gbros.tabslite.data.playlist.Playlist
import com.gbros.tabslite.data.tab.DraftSummary
import com.gbros.tabslite.data.tab.TabDraft
import com.gbros.tabslite.data.sync.PlaylistSync
import com.gbros.tabslite.data.sync.SyncState
import com.gbros.tabslite.data.chord.Instrument
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import java.io.File
import org.json.JSONObject
import com.gbros.tabslite.data.tag.TagColor
import com.gbros.tabslite.data.tag.TagRepository
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

/**
 * Upgrading a saved database to the current version with [AppDatabase.MIGRATIONS], opened as on Android;
 * Room checks the migrated schema when it opens it, so these also catch a table unlike a fresh install's
 */
@RunWith(RobolectricTestRunner::class)
class MigrationTest {
    /** The app context, whose database folder holds the test database */
    private val context = ApplicationProvider.getApplicationContext<Context>()
    /** The database file each test saves at an old version and then migrates */
    private val file = context.getDatabasePath("migration-test.db")
    /** The database [open] opened last, closed after each test; null until then */
    private var database: AppDatabase? = null

    /** Closes the database and deletes its file after each test */
    @After
    fun close() {
        database?.close()
        context.deleteDatabase(file.name)
    }

    /** Opens [file] with [AppDatabase.MIGRATIONS], migrating it to the current version */
    private fun open(): AppDatabase = Room.databaseBuilder(context, AppDatabase::class.java, file.name)
        .addMigrations(*AppDatabase.MIGRATIONS)
        .allowMainThreadQueries()
        .build()
        .also { database = it }

    /**
     * A database file at [version], made by [create]
     */
    private fun saved(version: Int, create: SQLiteDatabase.() -> Unit) {
        file.parentFile?.mkdirs()
        SQLiteDatabase.openOrCreateDatabase(file, null).use { db ->
            db.create()
            db.version = version
        }
    }

    @Test
    fun theFirstVersionUpgradesWithItsFavorites() = runBlocking {
        // version 1: tabs with numeric IDs and a favorite flag, and the tables the app no longer has
        saved(1) {
            execSQL(
                "CREATE TABLE tabs (id INTEGER PRIMARY KEY NOT NULL, song_id INTEGER NOT NULL, song_name TEXT NOT NULL, " +
                    "artist_name TEXT NOT NULL, type TEXT NOT NULL, part TEXT NOT NULL, version INTEGER NOT NULL, " +
                    "votes INTEGER NOT NULL, rating REAL NOT NULL, date INTEGER NOT NULL, status TEXT NOT NULL, " +
                    "preset_id INTEGER NOT NULL, tab_access_type TEXT NOT NULL, tp_version INTEGER NOT NULL, " +
                    "tonality_name TEXT NOT NULL, version_description TEXT NOT NULL, verified INTEGER NOT NULL, " +
                    "recording_is_acoustic INTEGER NOT NULL, recording_tonality_name TEXT NOT NULL, " +
                    "recording_performance TEXT NOT NULL, recording_artists TEXT NOT NULL, num_versions INTEGER NOT NULL, " +
                    "recommended TEXT NOT NULL, user_rating INTEGER NOT NULL, difficulty TEXT NOT NULL, tuning TEXT NOT NULL, " +
                    "capo INTEGER NOT NULL, url_web TEXT NOT NULL, strumming TEXT NOT NULL, videos_count INTEGER NOT NULL, " +
                    "pro_brother INTEGER NOT NULL, contributor_user_id INTEGER NOT NULL, contributor_user_name TEXT NOT NULL, " +
                    "content TEXT NOT NULL, favorite INTEGER NOT NULL DEFAULT 0)"
            )
            execSQL("CREATE TABLE chord_variation (id TEXT NOT NULL, chord_markers TEXT NOT NULL, PRIMARY KEY(id))")
            execSQL("CREATE TABLE plants (id TEXT NOT NULL, PRIMARY KEY(id))")
            execSQL("CREATE TABLE garden_plantings (id INTEGER NOT NULL, PRIMARY KEY(id))")
            for ((id, favorite) in listOf(123 to 1, 456 to 0)) {
                execSQL(
                    "INSERT INTO tabs VALUES ($id, 9, 'Song $id', 'Artist', 'Chords', '', 1, 10, 4.5, 0, 'approved', 0, " +
                        "'public', 0, 'Am', '', 1, 0, '', '', '', 2, '[]', 0, 'novice', 'E A D G B E', 2, '', '', 0, 0, 7, 'someone', " +
                        "'[ch]Am[/ch] old content', $favorite)"
                )
            }
        }

        val dataAccess = open().dataAccess()

        val tab = dataAccess.getTabInstance("7567-123")
        assertEquals("Song 123", tab.songName)
        assertEquals("7567-9", tab.songId)
        assertEquals(2, tab.capo)
        // content is downloaded again, in the current format
        assertEquals("", tab.content)
        assertEquals(
            listOf("7567-123"),
            dataAccess.getOrderedEntriesInPlaylist(Playlist.FAVORITES_PLAYLIST_ID).map { it.tabId },
        )
    }

    /**
     * The tables of version 17: playlists, per-tab settings and chord shapes, before playlist sync.
     * The playlist ID has no AUTOINCREMENT, so a deleted playlist's ID can be used again.
     */
    private fun SQLiteDatabase.createVersion17Tables() {
        execSQL(
            "CREATE TABLE tabs (id TEXT PRIMARY KEY NOT NULL, song_id TEXT NOT NULL DEFAULT '', song_name TEXT NOT NULL DEFAULT '', " +
                "song_genre TEXT NOT NULL DEFAULT '', artist_name TEXT NOT NULL DEFAULT '', artist_id TEXT NOT NULL DEFAULT '', " +
                "type TEXT NOT NULL DEFAULT '', part TEXT NOT NULL DEFAULT '', version INTEGER NOT NULL DEFAULT 0, " +
                "votes INTEGER NOT NULL DEFAULT 0, rating REAL NOT NULL DEFAULT 0.0, date INTEGER NOT NULL DEFAULT 0, " +
                "status TEXT NOT NULL DEFAULT '', tab_access_type TEXT NOT NULL DEFAULT 'public', tonality_name TEXT NOT NULL DEFAULT '', " +
                "version_description TEXT NOT NULL DEFAULT '', verified INTEGER NOT NULL DEFAULT 0, versions_count INTEGER NOT NULL DEFAULT 1, " +
                "recommended TEXT NOT NULL DEFAULT '', difficulty TEXT NOT NULL DEFAULT 'novice', tuning TEXT NOT NULL DEFAULT 'E A D G B E', " +
                "capo INTEGER NOT NULL DEFAULT 0, contributor_user_id TEXT NOT NULL DEFAULT '', " +
                "contributor_user_name TEXT NOT NULL DEFAULT 'Unregistered', content TEXT NOT NULL DEFAULT '', is_tab_ml INTEGER NOT NULL DEFAULT 0)"
        )
        execSQL(
            "CREATE TABLE chord_variation (id TEXT NOT NULL, chord_id TEXT NOT NULL, note_chord_markers TEXT NOT NULL, " +
                "open_chord_markers TEXT NOT NULL, muted_chord_markers TEXT NOT NULL, bar_chord_markers TEXT NOT NULL, " +
                "instrument TEXT NOT NULL DEFAULT 'Guitar', PRIMARY KEY(id))"
        )
        execSQL(
            "CREATE TABLE playlist (id INTEGER NOT NULL, user_created INTEGER NOT NULL, title TEXT NOT NULL, " +
                "date_created INTEGER NOT NULL, date_modified INTEGER NOT NULL, description TEXT NOT NULL, PRIMARY KEY(id))"
        )
        execSQL(
            "CREATE TABLE playlist_entry (entry_id INTEGER NOT NULL, playlist_id INTEGER NOT NULL, tab_id TEXT NOT NULL, " +
                "next_entry_id INTEGER, prev_entry_id INTEGER, date_added INTEGER NOT NULL, transpose INTEGER NOT NULL, PRIMARY KEY(entry_id))"
        )
        execSQL("CREATE TABLE preferences (name TEXT PRIMARY KEY NOT NULL, value TEXT NOT NULL)")
        execSQL("CREATE TABLE search_suggestions (query TEXT PRIMARY KEY NOT NULL, suggested_searches TEXT NOT NULL)")
        execSQL("CREATE TABLE tab_settings (tab_id TEXT PRIMARY KEY NOT NULL, font_size_sp REAL, autoscroll_slider_position REAL)")
    }

    @Test
    fun entriesLeftBehindByDeletedPlaylistsAreRemoved() = runBlocking {
        saved(17) {
            createVersion17Tables()
            execSQL("INSERT INTO tabs (id, song_name, recommended, content) VALUES ('7567-1', 'Song', '[]', '[tab]Am[/tab]')")
            execSQL("INSERT INTO playlist VALUES (3, 1, 'Sunday set', 1, 2, '')")
            execSQL("INSERT INTO playlist_entry VALUES (1, 3, '7567-1', NULL, NULL, 5, 0)")
            // playlist 4 was deleted, leaving its entry behind
            execSQL("INSERT INTO playlist_entry VALUES (2, 4, '7567-1', NULL, NULL, 5, 0)")
            // Favorites' and Popular's rows are only created on launch, so their entries stay
            execSQL("INSERT INTO playlist_entry VALUES (3, ${Playlist.FAVORITES_PLAYLIST_ID}, '7567-1', NULL, NULL, 5, 0)")
            execSQL("INSERT INTO playlist_entry VALUES (4, ${Playlist.TOP_TABS_PLAYLIST_ID}, '7567-1', NULL, NULL, 5, 0)")
        }

        val dataAccess = open().dataAccess()

        assertEquals(listOf(1), dataAccess.getAllEntriesInPlaylist(3).map { it.entryId })
        assertEquals(emptyList<Int>(), dataAccess.getAllEntriesInPlaylist(4).map { it.entryId })
        assertEquals(listOf(3), dataAccess.getAllEntriesInPlaylist(Playlist.FAVORITES_PLAYLIST_ID).map { it.entryId })
        assertEquals(listOf(4), dataAccess.getAllEntriesInPlaylist(Playlist.TOP_TABS_PLAYLIST_ID).map { it.entryId })
    }

    @Test
    fun playlistsFromBeforeSyncGetSyncIds() = runBlocking {
        saved(17) {
            createVersion17Tables()
            execSQL("INSERT INTO tabs (id, song_name, recommended, content) VALUES ('7567-1', 'Song', '[]', '[tab]Am[/tab]')")
            execSQL("INSERT INTO playlist VALUES (-1, 0, 'Favorites', 1, 1, '')")
            execSQL("INSERT INTO playlist VALUES (3, 1, 'Sunday set', 1, 2, 'for church')")
            execSQL("INSERT INTO playlist_entry VALUES (1, 3, '7567-1', NULL, NULL, 5, 2)")
            execSQL("INSERT INTO preferences VALUES ('useFlats', 'true')")
            execSQL("INSERT INTO tab_settings VALUES ('7567-1', 22.5, 0.4)")
            execSQL("INSERT INTO chord_variation VALUES ('Am-1', 'Am', '[]', '[]', '[]', '[]', 'Guitar')")
            execSQL("INSERT INTO chord_variation VALUES ('Am-2', 'Am', '[]', '[]', '[]', '[]', 'Banjo')")
        }

        val dataAccess = open().dataAccess()

        val playlist = dataAccess.getPlaylist(3)
        assertEquals("Sunday set", playlist.title)
        assertEquals(32, playlist.syncId.length)
        assertEquals(PlaylistSync.FAVORITES_SYNC_ID, dataAccess.getPlaylist(Playlist.FAVORITES_PLAYLIST_ID).syncId)
        assertEquals(listOf("7567-1" to 2), dataAccess.getOrderedEntriesInPlaylist(3).map { it.tabId to it.transpose })
        // the tab keeps its downloaded content and settings
        assertEquals("[tab]Am[/tab]", dataAccess.getTabInstance("7567-1").content)
        // tabs stored before private tabs are public: nobody is listed as a reader
        assertEquals(emptyList<String>(), dataAccess.getTabInstance("7567-1").readers)
        assertEquals(emptyList<String>(), dataAccess.getTabInstance("7567-1").sharedVia)
        assertEquals(22.5f, dataAccess.getTabSettings("7567-1")!!.fontSizeSp)
        // only guitar and ukulele shapes were stored before shapes were kept per tuning, and they were
        // all in standard tuning
        assertEquals(listOf("Am-1"), dataAccess.observeChordVariations("Am", Instrument.Guitar, "E A D G B E").first().map { it.varId })
        assertEquals("true", dataAccess.getPreferenceValue("useFlats"))
        // and unfinished tabs can be saved
        dataAccess.saveTabDraft(TabDraft("new", "{}"))
        assertEquals("{}", dataAccess.getTabDraft("new")?.draft)
    }

    @Test
    fun downloadedTabsForgetTheWrongTuningAndDifficulty() = runBlocking {
        saved(17) {
            createVersion17Tables()
            execSQL("INSERT INTO tabs (id, song_name, recommended, content) VALUES ('7567-1', 'Downloaded', '[]', '[tab]Am[/tab]')")
            execSQL("INSERT INTO tabs (id, song_name, recommended, content) VALUES ('7567-2', 'Search result', '[]', '')")
        }

        val dataAccess = open().dataAccess()

        assertEquals(true, dataAccess.getTabInstance("7567-1").hasUnknownDetails)
        assertEquals("[tab]Am[/tab]", dataAccess.getTabInstance("7567-1").content)
    }

    /**
     * The tables of [version], as Room exported its schema to `shared/schemas`
     */
    private fun SQLiteDatabase.createTablesFromSchema(version: Int) {
        val schema = listOf("../shared/schemas", "shared/schemas")
            .map { File(it, "com.gbros.tabslite.data.AppDatabase/$version.json") }
            .first { it.exists() }
        val entities = JSONObject(schema.readText()).getJSONObject("database").getJSONArray("entities")
        for (i in 0 until entities.length()) {
            val entity = entities.getJSONObject(i)
            val table = entity.getString("tableName")
            execSQL(entity.getString("createSql").replace("\${TABLE_NAME}", table))
            val indices = entity.optJSONArray("indices") ?: continue
            for (j in 0 until indices.length()) execSQL(indices.getJSONObject(j).getString("createSql").replace("\${TABLE_NAME}", table))
        }
    }

    @Test
    fun syncStatesTheAccountHadntConfirmedGoBackToWhatItLastAccepted() = runBlocking {
        saved(24) {
            createTablesFromSchema(24)
            execSQL("INSERT INTO sync_state VALUES ('confirmed', 'h1', 'c1', 0, NULL, NULL)")
            execSQL("INSERT INTO sync_state VALUES ('sent-after-h0', 'h1', 'c1', 1, 'h0', 'c0')")
            execSQL("INSERT INTO sync_state VALUES ('sent-first', 'h1', 'c1', 1, NULL, NULL)")
        }

        val dataAccess = open().dataAccess()

        // nor 'sent-first', which the account never accepted
        assertEquals(
            listOf(SyncState("confirmed", "h1", "c1"), SyncState("sent-after-h0", "h0", "c0")),
            dataAccess.getSyncStates().sortedBy { it.syncId },
        )
    }

    @Test
    fun combinedTabTypesSplitIntoATypeAndAnInstrument() = runBlocking {
        saved(25) {
            createTablesFromSchema(25)
            for ((id, type) in listOf("7567-1" to "Ukulele Chords", "7567-2" to "Bass Tabs", "7567-3" to "Drum Tabs", "7567-4" to "Chords", "7567-5" to "Tabs", "7567-6" to "Guitar Pro")) {
                execSQL("INSERT INTO tabs VALUES ('$id', '', '', '', '', '', '$type', '', 0, 0, 0.0, 0, '', '', '', '', 0, 0, 1, '[]', '', '', 0, '0', '', '', '[]', '[]')")
            }
        }

        val dataAccess = open().dataAccess()

        assertEquals(
            listOf("Chords" to "ukulele", "Tabs" to "bass", "Tabs" to "drums", "Chords" to "", "Tabs" to "", "Guitar Pro" to ""),
            (1..6).map { dataAccess.getTabInstance("7567-$it").let { tab -> tab.type to tab.instrument } },
        )
    }

    @Test
    fun savedDraftsAreListedWithTheirSongs() = runBlocking {
        // as the create screen encoded them, without the fields that have their default
        fun draft(content: String, songId: String?, songName: String, artistName: String) = JSONObject()
            .put("editing", JSONObject().put("content", content).apply { if (songId != null) put("songId", songId) })
            .put("songName", songName)
            .put("artistName", artistName)
            .toString()
        val version = draft("[Verse]\n{ch:Em7}Today is gonna be the day", "song-1", "Wonderwall", "Oasis")
        saved(30) {
            createTablesFromSchema(30)
            for ((editor, draft) in listOf("version:tab-1" to version, "new" to draft("{ch:G} {ch:C}", null, "", ""), "new#2" to "not JSON", "fix:tab-2" to draft("[Chorus]", "song-2", "Yesterday", "The Beatles"))) {
                execSQL("INSERT INTO tab_draft VALUES (?, ?)", arrayOf(editor, draft))
            }
        }

        val dataAccess = open().dataAccess()

        // the last saved first, since no date is known; one that can't be read is still there
        assertEquals(
            listOf(
                DraftSummary("fix:tab-2", "song-2", "Yesterday", "The Beatles", "[Chorus]", null),
                DraftSummary("new#2", null, "", "", "", null),
                DraftSummary("new", null, "", "", "G C", null),
                DraftSummary("version:tab-1", "song-1", "Wonderwall", "Oasis", "Today is gonna be the day", null),
            ),
            dataAccess.observeDrafts().first(),
        )
        assertEquals(version, dataAccess.getTabDraft("version:tab-1")?.draft)
        assertEquals("not JSON", dataAccess.getTabDraft("new#2")?.draft)
    }

    /** Saves a version 17 database with tabs with and without an author, and the [settings] stored in it */
    private fun savedWithOldTabs(settings: List<String>) = saved(17) {
        createVersion17Tables()
        fun tab(id: String, status: String, content: String = "[ch]Am[/ch]", author: String = "0") = execSQL(
            "INSERT INTO tabs (id, recommended, status, content, contributor_user_id) VALUES ('$id', '[]', '$status', '$content', '$author')"
        )
        tab("submitted", "pending")
        tab("favorite", "approved")
        tab("cached", "approved")
        tab("popular", "approved")
        tab("searchResult", "pending", content = "")
        tab("7567-1", "approved")
        tab("bobs", "pending", author = "bob")
        for ((index, id) in listOf("favorite", "7567-1", "bobs").withIndex()) {
            execSQL("INSERT INTO playlist_entry VALUES (${index + 1}, ${Playlist.FAVORITES_PLAYLIST_ID}, '$id', NULL, NULL, 5, 0)")
        }
        execSQL("INSERT INTO playlist_entry VALUES (9, ${Playlist.TOP_TABS_PLAYLIST_ID}, 'popular', NULL, NULL, 5, 0)")
        for (name in settings) execSQL("INSERT INTO preferences VALUES ('$name', 'x')")
    }

    @Test
    fun savedTabsWithNoAuthorFromOldVersionsAreNotedToBeClaimed() = runBlocking {
        savedWithOldTabs(listOf("FAVORITES_SORT", "POPULAR_SORT", "PLAYLIST_SORT", "AUTOSCROLL_DELAY", "INSTRUMENT", "USE_FLATS", "APP_THEME", "PIN_CHORDS", "FONT_STYLE"))

        val noted = open().dataAccess().getPreferenceValue(Preference.OLD_TABS_TO_CLAIM)

        assertEquals(setOf("submitted", "favorite"), noted?.split(',')?.toSet())
    }

    @Test
    fun noTabsAreNotedOnADeviceThatNeverHadAnOldVersion() = runBlocking {
        savedWithOldTabs(listOf("APP_THEME", "INSTRUMENT"))

        assertNull(open().dataAccess().getPreferenceValue(Preference.OLD_TABS_TO_CLAIM))
    }

    @Test
    fun moderatorsAnswersCanBeStoredAfterUpgrading() = runBlocking {
        savedWithOldTabs(emptyList())
        val fix = TabEditRequestType(tab_id = "favorite", content = "[ch]G[/ch]", summary = "typo")
        val declined = ReviewResponse("favorite", accountUid = "alice", isFix = true, isApproved = false, reason = "Say why.", fix = fix)
        val approved = ReviewResponse("submitted", accountUid = "alice", isFix = false, isApproved = true)
        val escalated = ReviewResponse("another", accountUid = "alice", isFix = false, isApproved = false, isEscalated = true)

        val dataAccess = open().dataAccess()
        dataAccess.replaceReviewResponses(listOf(declined, approved, escalated))

        assertEquals(setOf(declined, approved, escalated), dataAccess.getReviewResponses("alice").toSet())
        assertEquals("[ch]Am[/ch]", dataAccess.getTabInstance("submitted").content)
    }

    @Test
    fun suggestedFixesCanBeStoredAfterUpgrading() = runBlocking {
        savedWithOldTabs(emptyList())
        val fix = SuggestedFix("favorite", uid = "alice", content = "[ch]G[/ch]", versionDescription = "", difficulty = "novice", tuning = "E A D G B E", capo = 2)

        val dataAccess = open().dataAccess()
        dataAccess.saveSuggestedFix(fix)

        assertEquals(fix, dataAccess.getSuggestedFix("favorite", "alice"))
        assertNull(dataAccess.getSuggestedFix("favorite", "bob"))
    }

    @Test
    fun songsCanBeTaggedAfterUpgrading() = runBlocking {
        savedWithOldTabs(emptyList())

        val dataAccess = open().dataAccess()
        dataAccess.changeTags(listOf("favorite", "submitted"), emptySet(), emptySet(), listOf(TagRepository.NewTag("Campfire", TagColor.Teal.hex)), now = 5)

        assertEquals(listOf("Campfire" to TagColor.Teal.hex), dataAccess.getTags().map { it.name to it.color })
        assertEquals(setOf("favorite", "submitted"), dataAccess.getTaggedTabs().map { it.tabId }.toSet())
    }

    @Test
    fun searchesCanBeSavedAfterUpgrading() = runBlocking {
        savedWithOldTabs(emptyList())

        val dataAccess = open().dataAccess()
        val search = SavedSearch(name = "Oasis", query = "oasis", kinds = listOf("Chords"), tags = listOf("a"), recent = Recent.Played, dateCreated = 5)
        val id = dataAccess.insert(search).toInt()

        assertEquals(listOf(search.copy(id = id)), dataAccess.getSavedSearches())
    }

    @Test
    fun notesCanBeSavedOnTheDeviceAfterUpgrading() = runBlocking {
        savedWithOldTabs(emptyList())

        val dataAccess = open().dataAccess()
        dataAccess.upsert(DeviceNote("favorite", "Capo 2"))

        assertEquals("Capo 2", dataAccess.getDeviceNote("favorite")?.text)
        assertEquals(listOf("favorite"), dataAccess.getDeviceNoteTabIds())
    }

    @Test
    fun openedTabsCanBeRememberedAfterUpgrading() = runBlocking {
        savedWithOldTabs(emptyList())

        val dataAccess = open().dataAccess()
        assertEquals(false, dataAccess.observeHasPlayHistory().first())
        val play = dataAccess.recordOpened("favorite", openedAt = 5, continuesAfter = 0)
        dataAccess.setPlayed(play, playedAt = 6)

        assertEquals(listOf(RecentTab("favorite", at = 6)), dataAccess.observePlayedTabs().first())
    }
}
