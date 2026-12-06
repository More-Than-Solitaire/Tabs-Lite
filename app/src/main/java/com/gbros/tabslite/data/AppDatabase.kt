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
import com.gbros.tabslite.data.playlist.DataPlaylistEntry
import com.gbros.tabslite.data.playlist.Playlist
import com.gbros.tabslite.data.sync.PlaylistSync
import com.gbros.tabslite.data.sync.SyncState
import com.gbros.tabslite.data.tab.TabDataType
import com.gbros.tabslite.data.tab.TabSettings

const val DATABASE_NAME = "local-tabs-db"

/**
 * The Room database for this app
 */
@Database(entities = [TabDataType::class, ChordVariation::class, Playlist::class, DataPlaylistEntry::class, Preference::class, SearchSuggestions::class, TabSettings::class, SyncState::class], version = 18)
@TypeConverters(Converters::class)
abstract class AppDatabase : RoomDatabase() {
    abstract fun dataAccess(): DataAccess

    /**
     * Insert the passed tabs, replacing any that are already stored, with one multi-row statement
     * per [MAX_TABS_PER_STATEMENT] tabs in a single transaction. Every column is written, so this
     * has the same effect as Room's `@Upsert`.
     *
     * Room's list `@Upsert` runs a statement per tab (an INSERT, then an UPDATE for each tab that
     * already exists), which Sentry reports as an N+1 query when the empty playlist tabs are
     * downloaded at startup.
     */
    suspend fun upsertTabs(tabs: List<TabDataType>) {
        if (tabs.isEmpty()) return
        withTransaction {
            val db = openHelper.writableDatabase
            tabs.chunked(MAX_TABS_PER_STATEMENT).forEach { chunk ->
                db.execSQL(upsertTabsSql(chunk.size), chunk.flatMap { it.toBindArgs() }.toTypedArray())
            }
        }
    }

    companion object {
        // older SQLite versions (before Android 11) allow at most 999 bound parameters per statement
        private val MAX_TABS_PER_STATEMENT = 999 / TabDataType.COLUMNS.size

        private fun upsertTabsSql(tabCount: Int): String {
            val columns = TabDataType.COLUMNS.joinToString(",") { "`$it`" }
            val row = TabDataType.COLUMNS.joinToString(",", prefix = "(", postfix = ")") { "?" }
            return "INSERT OR REPLACE INTO `tabs` ($columns) VALUES ${List(tabCount) { row }.joinToString(",")}"
        }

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
                // playlist sync for Tabs Lite Plus: an ID that's the same on every device, plus the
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

        // Create and pre-populate the database. See this article for more details:
        // https://medium.com/google-developers/7-pro-tips-for-room-fbadea4bfbd1#4785
        private fun buildDatabase(context: Context): AppDatabase {
            return Room.databaseBuilder(context, AppDatabase::class.java, DATABASE_NAME)
                    .addMigrations(MIGRATION_1_2, MIGRATION_2_3, MIGRATION_3_4, MIGRATION_4_5,
                        MIGRATION_5_6, MIGRATION_6_7, MIGRATION_7_8, MIGRATION_8_9, MIGRATION_9_10,
                        MIGRATION_10_11, MIGRATION_11_12, MIGRATION_12_13, MIGRATION_13_14,
                        MIGRATION_14_15, MIGRATION_15_16, MIGRATION_16_17, MIGRATION_17_18)
                    .build()
        }
    }
}