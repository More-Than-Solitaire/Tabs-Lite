package com.gbros.tabslite.data

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.TypeConverters
import androidx.room.migration.Migration
import androidx.room.withTransaction
import androidx.sqlite.db.SupportSQLiteDatabase
import com.gbros.tabslite.data.chord.ChordVariation
import com.gbros.tabslite.data.playlist.PlaylistEntry
import com.gbros.tabslite.data.playlist.Playlist
import com.gbros.tabslite.data.sync.PlaylistSync
import com.gbros.tabslite.data.sync.SyncState
import com.gbros.tabslite.data.tab.Tab
import com.gbros.tabslite.data.tab.TabSettings
import java.io.File
import java.util.concurrent.Callable
import kotlin.time.Clock

const val DATABASE_NAME = "local-tabs-db"

/**
 * The Room database for this app
 */
@Database(entities = [Tab::class, ChordVariation::class, Playlist::class, PlaylistEntry::class, Preference::class, SearchSuggestions::class, TabSettings::class, SyncState::class], version = 19)
@TypeConverters(Converters::class)
abstract class AppDatabase : RoomDatabase() {
    abstract fun dataAccess(): DataAccess

    /**
     * Copy the playlists, their tabs and the settings saved in the database file [file] into this
     * (in-memory, see [inMemory]) database, reading the file without changing it. Screens watching
     * this database update once it's done.
     *
     * @return how many rows were copied
     */
    fun copySavedData(file: File): Int {
        if (!file.exists()) return 0
        // through Room's transaction, so it tells the screens' queries the tables changed
        return runInTransaction(Callable { SavedDataCopy.copy(file, openHelper.writableDatabase) })
    }

    // The bulk writes below use multi-row statements instead of Room's list @Insert/@Update/@Upsert,
    // which run one statement per row. Sentry reports those startup writes as N+1 queries.

    /**
     * Insert the passed tabs, replacing any that are already stored, in a single transaction. Every
     * column is written, so this has the same effect as Room's `@Upsert`.
     */
    suspend fun upsertTabs(tabs: List<Tab>) {
        if (tabs.isEmpty()) return
        withTransaction {
            openHelper.writableDatabase.insertRows("tabs", Tab.COLUMNS, tabs.map { it.toBindArgs() }, "REPLACE")
        }
    }

    /**
     * Replace the contents of the top tabs playlist with the passed tabs, in order, in a single
     * transaction. Tabs that aren't in the database yet are inserted (without content) so they
     * show up in the Popular list.
     */
    suspend fun replaceTopTabs(tabs: List<Tab>) {
        withTransaction {
            val db = openHelper.writableDatabase

            // pick the new entries' IDs up front so they can be inserted already linked, instead of
            // inserting them to get IDs and then updating each one's links
            val firstEntryId = nextPlaylistEntryId(db)
            dataAccess().clearPlaylist(Playlist.TOP_TABS_PLAYLIST_ID)
            db.insertRows("tabs", Tab.COLUMNS, tabs.map { it.toBindArgs() }, "IGNORE")

            val now = Clock.System.now().toEpochMilliseconds()
            val entries = tabs.mapIndexed { index, tab ->
                val entryId = firstEntryId + index
                val nextEntryId = if (index < tabs.lastIndex) entryId + 1 else null
                val prevEntryId = if (index > 0) entryId - 1 else null
                listOf(entryId, Playlist.TOP_TABS_PLAYLIST_ID, tab.tabId, nextEntryId, prevEntryId, now, 0)
            }
            db.insertRows("playlist_entry", PLAYLIST_ENTRY_COLUMNS, entries, "ABORT")
        }
    }

    companion object {
        // older SQLite versions (before Android 11) allow at most 999 bound parameters per statement
        private const val MAX_BOUND_PARAMETERS = 999

        /**
         * The playlist_entry columns, in the order [replaceTopTabs] builds its rows
         */
        private val PLAYLIST_ENTRY_COLUMNS = listOf("entry_id", "playlist_id", "tab_id", "next_entry_id", "prev_entry_id", "date_added", "transpose")

        /**
         * Insert the passed rows (values in [columns] order) using as few statements as SQLite's
         * parameter limit allows. [conflict] is the SQLite conflict clause: REPLACE, IGNORE or ABORT.
         */
        private fun SupportSQLiteDatabase.insertRows(table: String, columns: List<String>, rows: List<List<Any?>>, conflict: String) {
            val columnList = columns.joinToString(",") { "`$it`" }
            val row = columns.joinToString(",", prefix = "(", postfix = ")") { "?" }
            rows.chunked(MAX_BOUND_PARAMETERS / columns.size).forEach { chunk ->
                val values = List(chunk.size) { row }.joinToString(",")
                execSQL("INSERT OR $conflict INTO `$table` ($columnList) VALUES $values", chunk.flatten().toTypedArray())
            }
        }

        /**
         * The ID SQLite would give the next new playlist entry. Databases created on a fresh install
         * use AUTOINCREMENT for this table, which never reuses an ID, so respect its sequence too.
         */
        private fun nextPlaylistEntryId(db: SupportSQLiteDatabase): Int {
            val maxEntryId = db.query("SELECT IFNULL(MAX(entry_id), 0) FROM playlist_entry").use { cursor ->
                if (cursor.moveToFirst()) cursor.getInt(0) else 0
            }
            val hasSequenceTable = db.query("SELECT 1 FROM sqlite_master WHERE type = 'table' AND name = 'sqlite_sequence'").use { cursor ->
                cursor.moveToFirst()
            }
            val sequence = if (!hasSequenceTable) 0 else db.query("SELECT seq FROM sqlite_sequence WHERE name = 'playlist_entry'").use { cursor ->
                if (cursor.moveToFirst()) cursor.getInt(0) else 0
            }
            return maxOf(maxEntryId, sequence) + 1
        }

        /**
         * A new, empty database that only lives in memory, for when the device storage is too full
         * to open the saved one. Nothing written to it is saved. Fill it with [copySavedData].
         */
        fun inMemory(context: Context): AppDatabase = Room.inMemoryDatabaseBuilder(context, AppDatabase::class.java).build()

        // For Singleton instantiation
        @Volatile private var instance: AppDatabase? = null

        fun getInstance(context: Context): AppDatabase {
            return instance ?: synchronized(this) {
                instance ?: buildDatabase(context).also { instance = it }
            }
        }

        private val MIGRATION_1_2 = object : Migration(1, 2) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE tabs ADD COLUMN transposed INTEGER NOT NULL DEFAULT 0")
            }
        }
        private val MIGRATION_2_3 = object : Migration(2, 3) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("DROP TABLE garden_plantings")
                db.execSQL("DROP TABLE plants")
            }
        }
        private val MIGRATION_3_4 = object : Migration(3, 4) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("DROP TABLE chord_variation")
                db.execSQL("CREATE TABLE IF NOT EXISTS chord_variation (id TEXT NOT NULL, chord_id TEXT NOT NULL, chord_markers TEXT NOT NULL, PRIMARY KEY(id))")
            }
        }
        private val MIGRATION_4_5 = object : Migration(4, 5) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("DROP TABLE chord_variation")
                db.execSQL("CREATE TABLE IF NOT EXISTS chord_variation (id TEXT NOT NULL, chord_id TEXT NOT NULL, note_chord_markers TEXT NOT NULL, open_chord_markers TEXT NOT NULL, muted_chord_markers TEXT NOT NULL, bar_chord_markers TEXT NOT NULL, PRIMARY KEY(id))")
            }
        }
        private val MIGRATION_5_6 = object : Migration(5, 6) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE tabs ADD COLUMN favorite_time INTEGER DEFAULT NULL")
            }
        }
        private val MIGRATION_6_7 = object : Migration(6, 7) {
            // add the playlist functionality / data
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("CREATE TABLE IF NOT EXISTS playlist (id INTEGER NOT NULL, user_created INTEGER NOT NULL, title TEXT NOT NULL, date_created INTEGER NOT NULL, date_modified INTEGER NOT NULL, description TEXT NOT NULL, PRIMARY KEY(id))")
                db.execSQL("CREATE TABLE IF NOT EXISTS playlist_entry (id INTEGER NOT NULL, playlist_id INTEGER NOT NULL, tab_id INTEGER NOT NULL, next_entry_id INTEGER, prev_entry_id INTEGER, date_added INTEGER NOT NULL, transpose INTEGER NOT NULL, PRIMARY KEY(id))")
            }
        }
        private val MIGRATION_7_8 = object : Migration(7, 8) {
            // migrate favorites over to the playlist with special ID -1
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("INSERT INTO playlist_entry (playlist_id, tab_id, next_entry_id, prev_entry_id, date_added, transpose) SELECT -1, id, NULL, NULL, favorite_time, transposed FROM tabs WHERE favorite IS 1")
            }
        }
        private val MIGRATION_8_9 = object : Migration(8, 9) {
            // rename playlist_entry.id to playlist_entry.entry_id
            // remove unused columns from tabs table
            override fun migrate(db: SupportSQLiteDatabase) {
                // create new temp table
                db.execSQL("CREATE TABLE IF NOT EXISTS playlist_entry_new (entry_id INTEGER NOT NULL, playlist_id INTEGER NOT NULL, tab_id INTEGER NOT NULL, next_entry_id INTEGER, prev_entry_id INTEGER, date_added INTEGER NOT NULL, transpose INTEGER NOT NULL, PRIMARY KEY(entry_id))")

                // copy data from old table to new
                db.execSQL("INSERT INTO playlist_entry_new (entry_id, playlist_id, tab_id, next_entry_id, prev_entry_id, date_added, transpose) SELECT id, playlist_id, tab_id, next_entry_id, prev_entry_id, date_added, transpose FROM playlist_entry")

                // delete old playlist_entry table
                db.execSQL("DROP TABLE playlist_entry")

                // rename new table to playlist_entry
                db.execSQL("ALTER TABLE playlist_entry_new RENAME TO playlist_entry")
            }
        }
        private val MIGRATION_9_10 = object : Migration(9, 10) {
            // rename playlist_entry.id to playlist_entry.entry_id
            // remove unused columns from tabs table
            override fun migrate(db: SupportSQLiteDatabase) {
                // ***** drop favorite, favorite_time, and transposed columns from 'tabs' table *****
                // Create new table with columns removed
                db.execSQL("CREATE TABLE tabs_new (" +
                        "id INTEGER PRIMARY KEY NOT NULL," +
                        "song_id INTEGER NOT NULL DEFAULT -1," +
                        "song_name TEXT NOT NULL DEFAULT ''," +
                        "artist_name TEXT NOT NULL DEFAULT ''," +
                        "type TEXT NOT NULL DEFAULT ''," +
                        "part TEXT NOT NULL DEFAULT ''," +
                        "version INTEGER NOT NULL DEFAULT 0," +
                        "votes INTEGER NOT NULL DEFAULT 0," +
                        "rating REAL NOT NULL DEFAULT 0.0," +
                        "date INTEGER NOT NULL DEFAULT 0," +
                        "status TEXT NOT NULL DEFAULT ''," +
                        "preset_id INTEGER NOT NULL DEFAULT 0," +
                        "tab_access_type TEXT NOT NULL DEFAULT 'public'," +
                        "tp_version INTEGER NOT NULL DEFAULT 0," +
                        "tonality_name TEXT NOT NULL DEFAULT ''," +
                        "version_description TEXT NOT NULL DEFAULT ''," +
                        "verified INTEGER NOT NULL DEFAULT 0," +
                        "recording_is_acoustic INTEGER NOT NULL DEFAULT 0," +
                        "recording_tonality_name TEXT NOT NULL DEFAULT ''," +
                        "recording_performance TEXT NOT NULL DEFAULT ''," +
                        "recording_artists TEXT NOT NULL DEFAULT ''," +
                        "num_versions INTEGER NOT NULL DEFAULT 1," +
                        "recommended TEXT NOT NULL DEFAULT ''," +
                        "user_rating INTEGER NOT NULL DEFAULT 0," +
                        "difficulty TEXT NOT NULL DEFAULT 'novice'," +
                        "tuning TEXT NOT NULL DEFAULT 'E A D G B E'," +
                        "capo INTEGER NOT NULL DEFAULT 0," +
                        "url_web TEXT NOT NULL DEFAULT ''," +
                        "strumming TEXT NOT NULL DEFAULT ''," +
                        "videos_count INTEGER NOT NULL DEFAULT 0," +
                        "pro_brother INTEGER NOT NULL DEFAULT 0," +
                        "contributor_user_id INTEGER NOT NULL DEFAULT -1," +
                        "contributor_user_name TEXT NOT NULL DEFAULT ''," +
                        "content TEXT NOT NULL DEFAULT ''" +
                        ")"
                )

                // Copy the data from the old table to the new table
                db.execSQL("INSERT INTO tabs_new SELECT " +
                        "id, song_id, song_name, artist_name, type, part, version, votes, rating, date, status, " +
                        "preset_id, tab_access_type, tp_version, tonality_name, version_description, verified, " +
                        "recording_is_acoustic, recording_tonality_name, recording_performance, recording_artists, " +
                        "num_versions, recommended, user_rating, difficulty, tuning, capo, url_web, strumming, " +
                        "videos_count, pro_brother, contributor_user_id, contributor_user_name, content " +
                        "FROM tabs"
                )

                // Drop the old table
                db.execSQL("DROP TABLE tabs")

                // Rename the new table to the original table name
                db.execSQL("ALTER TABLE tabs_new RENAME TO tabs")
            }
        }
        private val MIGRATION_10_11 = object : Migration(10, 11) {
            // add empty user preferences table
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("CREATE TABLE preferences (name TEXT PRIMARY KEY NOT NULL, value TEXT NOT NULL)")
            }
        }
        private val MIGRATION_11_12 = object : Migration(11, 12) {
            // add empty user preferences table
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("CREATE TABLE search_suggestions (query TEXT PRIMARY KEY NOT NULL, suggested_searches TEXT NOT NULL)")
            }
        }
        private val MIGRATION_12_13 = object : Migration(12, 13) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE chord_variation ADD COLUMN instrument TEXT NOT NULL DEFAULT 'Guitar'")
            }
        }
        private val MIGRATION_13_14 = object : Migration(13, 14) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE tabs ADD COLUMN artist_id INTEGER NOT NULL DEFAULT 0")
            }
        }

        private val MIGRATION_14_15 = object : Migration(14, 15) {
            override fun migrate(db: SupportSQLiteDatabase) {
                // clear content column
                db.execSQL("UPDATE tabs SET content = ''")
            }
        }

        private val MIGRATION_15_16 = object : Migration(15, 16) {
            override fun migrate(db: SupportSQLiteDatabase) {
                // Create a new tabs table with the correct schema (new columns and column types)
                db.execSQL("DROP TABLE IF EXISTS tabs_new")
                db.execSQL("CREATE TABLE tabs_new (" +
                        " id TEXT PRIMARY KEY NOT NULL," +
                        " song_id TEXT NOT NULL DEFAULT ''," +
                        " song_name TEXT NOT NULL DEFAULT ''," +
                        " song_genre TEXT NOT NULL DEFAULT ''," +
                        " artist_name TEXT NOT NULL DEFAULT ''," +
                        " artist_id TEXT NOT NULL DEFAULT ''," +
                        " type TEXT NOT NULL DEFAULT ''," +
                        " part TEXT NOT NULL DEFAULT ''," +
                        " version INTEGER NOT NULL DEFAULT 0," +
                        " votes INTEGER NOT NULL DEFAULT 0," +
                        " rating REAL NOT NULL DEFAULT 0.0," +
                        " date INTEGER NOT NULL DEFAULT 0," +
                        " status TEXT NOT NULL DEFAULT ''," +
                        " tab_access_type TEXT NOT NULL DEFAULT 'public'," +
                        " tonality_name TEXT NOT NULL DEFAULT ''," +
                        " version_description TEXT NOT NULL DEFAULT ''," +
                        " verified INTEGER NOT NULL DEFAULT 0," +
                        " versions_count INTEGER NOT NULL DEFAULT 1," +
                        " recommended TEXT NOT NULL DEFAULT ''," +
                        " difficulty TEXT NOT NULL DEFAULT 'novice'," +
                        " tuning TEXT NOT NULL DEFAULT 'E A D G B E'," +
                        " capo INTEGER NOT NULL DEFAULT 0," +
                        " contributor_user_id TEXT NOT NULL DEFAULT ''," +
                        " contributor_user_name TEXT NOT NULL DEFAULT 'Unregistered'," +
                        " content TEXT NOT NULL DEFAULT ''," +
                        " is_tab_ml INTEGER NOT NULL DEFAULT 0" +
                        ");")

                // Copy the data from the old table to the new table
                db.execSQL("INSERT INTO tabs_new (" +
                        " id, song_id, song_name, artist_name, type, part, version, votes, rating, date, status," +
                        " tab_access_type, tonality_name, version_description, verified," +
                        " versions_count, recommended, difficulty, tuning, capo," +
                        " contributor_user_id, contributor_user_name, content, artist_id" +
                        ")" +
                        "SELECT" +
                        " '7567-' || CAST(id AS TEXT), '7567-' || CAST(song_id AS TEXT), song_name, artist_name, type, part, version, votes, rating, date, status," +
                        " tab_access_type, tonality_name, version_description, verified," +
                        " num_versions, recommended, difficulty, tuning, capo," +
                        " CAST(contributor_user_id AS TEXT), contributor_user_name, content, '7567-' || CAST(artist_id AS TEXT)" +
                        "FROM tabs;")

                // clear content column
                db.execSQL("UPDATE tabs SET content = ''")

                // ----------------------------------------------------------------

                // now update the playlist_entry table so tab_id is TEXT
                db.execSQL("DROP TABLE IF EXISTS playlist_entry_new")
                db.execSQL("CREATE TABLE playlist_entry_new (" +
                        " entry_id INTEGER NOT NULL," +
                        " playlist_id INTEGER NOT NULL," +
                        " tab_id TEXT NOT NULL, " + // Changed from INTEGER to TEXT
                        " next_entry_id INTEGER," +
                        " prev_entry_id INTEGER," +
                        " date_added INTEGER NOT NULL," +
                        " transpose INTEGER NOT NULL," +
                        " PRIMARY KEY(entry_id)" +
                        ");")

                // Copy data from the old table to the new, converting the tab_id
                db.execSQL("INSERT INTO playlist_entry_new (entry_id, playlist_id, tab_id, next_entry_id, prev_entry_id, date_added, transpose) " +
                        "SELECT" +
                        " entry_id," +
                        " playlist_id," +
                        " '7567-' || CAST(tab_id AS TEXT)," + // Convert tab_id from INTEGER to TEXT with prefix
                        " next_entry_id," +
                        " prev_entry_id," +
                        " date_added," +
                        " transpose " +
                        "FROM playlist_entry;")


                // Drop the old table
                db.execSQL("DROP TABLE tabs;")
                // Rename the new table to the original table name"
                db.execSQL("ALTER TABLE tabs_new RENAME TO tabs;")
                // Delete the old playlist_entry table
                db.execSQL("DROP TABLE playlist_entry;")
                // Rename the new table to the original table name
                db.execSQL("ALTER TABLE playlist_entry_new RENAME TO playlist_entry;")
            }
        }

        private val MIGRATION_16_17 = object : Migration(16, 17) {
            override fun migrate(db: SupportSQLiteDatabase) {
                // per-tab display settings (zoom level and autoscroll speed)
                db.execSQL("CREATE TABLE IF NOT EXISTS tab_settings (" +
                        " tab_id TEXT PRIMARY KEY NOT NULL," +
                        " font_size_sp REAL," +
                        " autoscroll_slider_position REAL" +
                        ")")
            }
        }

        private val MIGRATION_17_18 = object : Migration(17, 18) {
            override fun migrate(db: SupportSQLiteDatabase) {
                // playlist sync for Tabs Lite Pro: an ID that's the same on every device, plus the
                // hash each playlist had when it was last in sync with the account
                db.execSQL("ALTER TABLE playlist ADD COLUMN sync_id TEXT NOT NULL DEFAULT ''")
                db.execSQL("UPDATE playlist SET sync_id = lower(hex(randomblob(16)))")
                db.execSQL("UPDATE playlist SET sync_id = '${PlaylistSync.FAVORITES_SYNC_ID}' WHERE id = ${Playlist.FAVORITES_PLAYLIST_ID}")
                db.execSQL("UPDATE playlist SET sync_id = '${Playlist.TOP_TABS_SYNC_ID}' WHERE id = ${Playlist.TOP_TABS_PLAYLIST_ID}")
                db.execSQL("CREATE UNIQUE INDEX IF NOT EXISTS index_playlist_sync_id ON playlist (sync_id)")
                db.execSQL("CREATE TABLE IF NOT EXISTS sync_state (" +
                        " sync_id TEXT NOT NULL," +
                        " last_synced_hash TEXT NOT NULL," +
                        " PRIMARY KEY(sync_id)" +
                        ")")
            }
        }

        private val MIGRATION_18_19 = object : Migration(18, 19) {
            override fun migrate(db: SupportSQLiteDatabase) {
                // chord shapes are stored per tuning, so the same shape id can be stored for more
                // than one instrument and tuning; the stored ones are all in standard tuning
                db.execSQL("CREATE TABLE chord_variation_new (id TEXT NOT NULL, chord_id TEXT NOT NULL, note_chord_markers TEXT NOT NULL, open_chord_markers TEXT NOT NULL, muted_chord_markers TEXT NOT NULL, bar_chord_markers TEXT NOT NULL, instrument TEXT NOT NULL, tuning TEXT NOT NULL, PRIMARY KEY(id, instrument, tuning))")
                db.execSQL("INSERT INTO chord_variation_new SELECT id, chord_id, note_chord_markers, open_chord_markers, muted_chord_markers, bar_chord_markers, instrument, CASE instrument WHEN 'Ukulele' THEN 'G C E A' ELSE 'E A D G B E' END FROM chord_variation WHERE instrument IN ('Guitar', 'Ukulele')")
                db.execSQL("DROP TABLE chord_variation")
                db.execSQL("ALTER TABLE chord_variation_new RENAME TO chord_variation")
            }
        }

        // Create and pre-populate the database. See this article for more details:
        // https://medium.com/google-developers/7-pro-tips-for-room-fbadea4bfbd1#4785
        private fun buildDatabase(context: Context): AppDatabase {
            return Room.databaseBuilder(context, AppDatabase::class.java, DATABASE_NAME)
                    .addMigrations(MIGRATION_1_2, MIGRATION_2_3, MIGRATION_3_4, MIGRATION_4_5,
                        MIGRATION_5_6, MIGRATION_6_7, MIGRATION_7_8, MIGRATION_8_9, MIGRATION_9_10,
                        MIGRATION_10_11, MIGRATION_11_12, MIGRATION_12_13, MIGRATION_13_14,
                        MIGRATION_14_15, MIGRATION_15_16, MIGRATION_16_17, MIGRATION_17_18, MIGRATION_18_19)
                    .build()
        }
    }
}