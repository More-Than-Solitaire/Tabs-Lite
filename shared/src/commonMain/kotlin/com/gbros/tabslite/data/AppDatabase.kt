package com.gbros.tabslite.data

import androidx.room.ConstructedBy
import androidx.room.Database
import androidx.room.RoomDatabase
import androidx.room.RoomDatabaseConstructor
import androidx.room.PooledConnection
import androidx.room.TypeConverters
import androidx.room.immediateTransaction
import androidx.room.migration.Migration
import androidx.room.useWriterConnection
import androidx.sqlite.SQLiteConnection
import androidx.sqlite.SQLiteStatement
import androidx.sqlite.execSQL
import com.gbros.tabslite.data.chord.ChordVariation
import com.gbros.tabslite.data.playlist.Playlist
import com.gbros.tabslite.data.playlist.PlaylistEntry
import com.gbros.tabslite.data.sync.PlaylistSync
import com.gbros.tabslite.data.sync.SavedSyncState
import com.gbros.tabslite.data.sync.SyncState
import com.gbros.tabslite.data.tab.Tab
import com.gbros.tabslite.data.tab.TabDraft
import com.gbros.tabslite.data.tab.TabSettings
import kotlin.time.Clock

const val DATABASE_NAME = "local-tabs-db"

/**
 * The Room database for this app. Each platform builds it (on Android, `AppDatabase.getInstance`
 * in androidMain) with [MIGRATIONS].
 */
@Database(entities = [Tab::class, ChordVariation::class, Playlist::class, PlaylistEntry::class, Preference::class, SearchSuggestions::class, TabSettings::class, SyncState::class, SavedSyncState::class, TabDraft::class], version = 25)
@TypeConverters(Converters::class)
@ConstructedBy(AppDatabaseConstructor::class)
abstract class AppDatabase : RoomDatabase() {
    abstract fun dataAccess(): DataAccess

    // The bulk writes below use multi-row statements instead of Room's list @Insert/@Update/@Upsert,
    // which run one statement per row. Sentry reports those startup writes as N+1 queries.

    /**
     * Insert the passed tabs, replacing any that are already stored, in a single transaction. Every
     * column is written, so this has the same effect as Room's `@Upsert`.
     */
    suspend fun upsertTabs(tabs: List<Tab>) {
        if (tabs.isEmpty()) return
        useWriterConnection { transactor ->
            transactor.immediateTransaction<Unit> {
                insertRows("tabs", Tab.COLUMNS, tabs.map { it.toBindArgs() }, "REPLACE")
            }
        }
    }

    /**
     * Replace the contents of the top tabs playlist with the passed tabs, in order, in a single
     * transaction. Tabs that aren't in the database yet are inserted (without content) so they
     * show up in the Popular list.
     */
    suspend fun replaceTopTabs(tabs: List<Tab>) {
        useWriterConnection { transactor ->
            transactor.immediateTransaction<Unit> {
                // pick the new entries' IDs up front so they can be inserted already linked, instead of
                // inserting them to get IDs and then updating each one's links
                val firstEntryId = nextPlaylistEntryId()
                execute("DELETE FROM playlist_entry WHERE playlist_id = ?", listOf(Playlist.TOP_TABS_PLAYLIST_ID))
                insertRows("tabs", Tab.COLUMNS, tabs.map { it.toBindArgs() }, "IGNORE")

                val now = Clock.System.now().toEpochMilliseconds()
                val entries = tabs.mapIndexed { index, tab ->
                    val entryId = firstEntryId + index
                    val nextEntryId = if (index < tabs.lastIndex) entryId + 1 else null
                    val prevEntryId = if (index > 0) entryId - 1 else null
                    PlaylistEntry(entryId, Playlist.TOP_TABS_PLAYLIST_ID, tab.tabId, nextEntryId, prevEntryId, dateAdded = now, transpose = 0)
                }
                insertRows("playlist_entry", PlaylistEntry.COLUMNS, entries.map { it.toBindArgs() }, "ABORT")
            }
        }
    }

    companion object {
        // older SQLite versions (before Android 11) allow at most 999 bound parameters per statement
        private const val MAX_BOUND_PARAMETERS = 999


        /**
         * Insert the passed rows (values in [columns] order) using as few statements as SQLite's
         * parameter limit allows. [conflict] is the SQLite conflict clause: REPLACE, IGNORE or ABORT.
         */
        private suspend fun PooledConnection.insertRows(table: String, columns: List<String>, rows: List<List<Any?>>, conflict: String) {
            val columnList = columns.joinToString(",") { "`$it`" }
            val row = columns.joinToString(",", prefix = "(", postfix = ")") { "?" }
            rows.chunked(MAX_BOUND_PARAMETERS / columns.size).forEach { chunk ->
                val values = List(chunk.size) { row }.joinToString(",")
                execute("INSERT OR $conflict INTO `$table` ($columnList) VALUES $values", chunk.flatten())
            }
        }

        /**
         * Run [sql] with [args] bound, the way `SupportSQLiteDatabase.execSQL(sql, args)` binds
         * them
         */
        private suspend fun PooledConnection.execute(sql: String, args: List<Any?> = emptyList()) {
            usePrepared(sql) { statement ->
                args.forEachIndexed { index, value -> statement.bindValue(index + 1, value) }
                statement.step()
            }
        }

        private fun SQLiteStatement.bindValue(index: Int, value: Any?) {
            when (value) {
                null -> bindNull(index)
                is String -> bindText(index, value)
                is Boolean -> bindLong(index, if (value) 1 else 0)
                is Int -> bindLong(index, value.toLong())
                is Long -> bindLong(index, value)
                is Float -> bindDouble(index, value.toDouble())
                is Double -> bindDouble(index, value)
                is ByteArray -> bindBlob(index, value)
                else -> bindText(index, value.toString())
            }
        }

        /**
         * The ID SQLite would give the next new playlist entry. Databases created on a fresh install
         * use AUTOINCREMENT for this table, which never reuses an ID, so respect its sequence too.
         */
        private suspend fun PooledConnection.nextPlaylistEntryId(): Int {
            val maxEntryId = usePrepared("SELECT IFNULL(MAX(entry_id), 0) FROM playlist_entry") { statement ->
                if (statement.step()) statement.getInt(0) else 0
            }
            val hasSequenceTable = usePrepared("SELECT 1 FROM sqlite_master WHERE type = 'table' AND name = 'sqlite_sequence'") { statement ->
                statement.step()
            }
            val sequence = if (!hasSequenceTable) 0 else usePrepared("SELECT seq FROM sqlite_sequence WHERE name = 'playlist_entry'") { statement ->
                if (statement.step()) statement.getInt(0) else 0
            }
            return maxOf(maxEntryId, sequence) + 1
        }


        private val MIGRATION_1_2 = object : Migration(1, 2) {
            override fun migrate(connection: SQLiteConnection) {
                connection.execSQL("ALTER TABLE tabs ADD COLUMN transposed INTEGER NOT NULL DEFAULT 0")
            }
        }
        private val MIGRATION_2_3 = object : Migration(2, 3) {
            override fun migrate(connection: SQLiteConnection) {
                connection.execSQL("DROP TABLE garden_plantings")
                connection.execSQL("DROP TABLE plants")
            }
        }
        private val MIGRATION_3_4 = object : Migration(3, 4) {
            override fun migrate(connection: SQLiteConnection) {
                connection.execSQL("DROP TABLE chord_variation")
                connection.execSQL("CREATE TABLE IF NOT EXISTS chord_variation (id TEXT NOT NULL, chord_id TEXT NOT NULL, chord_markers TEXT NOT NULL, PRIMARY KEY(id))")
            }
        }
        private val MIGRATION_4_5 = object : Migration(4, 5) {
            override fun migrate(connection: SQLiteConnection) {
                connection.execSQL("DROP TABLE chord_variation")
                connection.execSQL("CREATE TABLE IF NOT EXISTS chord_variation (id TEXT NOT NULL, chord_id TEXT NOT NULL, note_chord_markers TEXT NOT NULL, open_chord_markers TEXT NOT NULL, muted_chord_markers TEXT NOT NULL, bar_chord_markers TEXT NOT NULL, PRIMARY KEY(id))")
            }
        }
        private val MIGRATION_5_6 = object : Migration(5, 6) {
            override fun migrate(connection: SQLiteConnection) {
                connection.execSQL("ALTER TABLE tabs ADD COLUMN favorite_time INTEGER DEFAULT NULL")
            }
        }
        private val MIGRATION_6_7 = object : Migration(6, 7) {
            // add the playlist functionality / data
            override fun migrate(connection: SQLiteConnection) {
                connection.execSQL("CREATE TABLE IF NOT EXISTS playlist (id INTEGER NOT NULL, user_created INTEGER NOT NULL, title TEXT NOT NULL, date_created INTEGER NOT NULL, date_modified INTEGER NOT NULL, description TEXT NOT NULL, PRIMARY KEY(id))")
                connection.execSQL("CREATE TABLE IF NOT EXISTS playlist_entry (id INTEGER NOT NULL, playlist_id INTEGER NOT NULL, tab_id INTEGER NOT NULL, next_entry_id INTEGER, prev_entry_id INTEGER, date_added INTEGER NOT NULL, transpose INTEGER NOT NULL, PRIMARY KEY(id))")
            }
        }
        private val MIGRATION_7_8 = object : Migration(7, 8) {
            // migrate favorites over to the playlist with special ID -1. Favorites from before version 6
            // have no favorite_time, and date_added can't be null.
            override fun migrate(connection: SQLiteConnection) {
                connection.execSQL("INSERT INTO playlist_entry (playlist_id, tab_id, next_entry_id, prev_entry_id, date_added, transpose) SELECT -1, id, NULL, NULL, IFNULL(favorite_time, 0), transposed FROM tabs WHERE favorite IS 1")
            }
        }
        private val MIGRATION_8_9 = object : Migration(8, 9) {
            // rename playlist_entry.id to playlist_entry.entry_id
            // remove unused columns from tabs table
            override fun migrate(connection: SQLiteConnection) {
                // create new temp table
                connection.execSQL("CREATE TABLE IF NOT EXISTS playlist_entry_new (entry_id INTEGER NOT NULL, playlist_id INTEGER NOT NULL, tab_id INTEGER NOT NULL, next_entry_id INTEGER, prev_entry_id INTEGER, date_added INTEGER NOT NULL, transpose INTEGER NOT NULL, PRIMARY KEY(entry_id))")

                // copy data from old table to new
                connection.execSQL("INSERT INTO playlist_entry_new (entry_id, playlist_id, tab_id, next_entry_id, prev_entry_id, date_added, transpose) SELECT id, playlist_id, tab_id, next_entry_id, prev_entry_id, date_added, transpose FROM playlist_entry")

                // delete old playlist_entry table
                connection.execSQL("DROP TABLE playlist_entry")

                // rename new table to playlist_entry
                connection.execSQL("ALTER TABLE playlist_entry_new RENAME TO playlist_entry")
            }
        }
        private val MIGRATION_9_10 = object : Migration(9, 10) {
            // remove unused columns from tabs table
            override fun migrate(connection: SQLiteConnection) {
                // ***** drop favorite, favorite_time, and transposed columns from 'tabs' table *****
                // Create new table with columns removed
                connection.execSQL("CREATE TABLE tabs_new (" +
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
                connection.execSQL("INSERT INTO tabs_new SELECT " +
                        "id, song_id, song_name, artist_name, type, part, version, votes, rating, date, status, " +
                        "preset_id, tab_access_type, tp_version, tonality_name, version_description, verified, " +
                        "recording_is_acoustic, recording_tonality_name, recording_performance, recording_artists, " +
                        "num_versions, recommended, user_rating, difficulty, tuning, capo, url_web, strumming, " +
                        "videos_count, pro_brother, contributor_user_id, contributor_user_name, content " +
                        "FROM tabs"
                )

                // Drop the old table
                connection.execSQL("DROP TABLE tabs")

                // Rename the new table to the original table name
                connection.execSQL("ALTER TABLE tabs_new RENAME TO tabs")
            }
        }
        private val MIGRATION_10_11 = object : Migration(10, 11) {
            // add empty user preferences table
            override fun migrate(connection: SQLiteConnection) {
                connection.execSQL("CREATE TABLE preferences (name TEXT PRIMARY KEY NOT NULL, value TEXT NOT NULL)")
            }
        }
        private val MIGRATION_11_12 = object : Migration(11, 12) {
            // add empty search suggestions table
            override fun migrate(connection: SQLiteConnection) {
                connection.execSQL("CREATE TABLE search_suggestions (query TEXT PRIMARY KEY NOT NULL, suggested_searches TEXT NOT NULL)")
            }
        }
        private val MIGRATION_12_13 = object : Migration(12, 13) {
            override fun migrate(connection: SQLiteConnection) {
                connection.execSQL("ALTER TABLE chord_variation ADD COLUMN instrument TEXT NOT NULL DEFAULT 'Guitar'")
            }
        }
        private val MIGRATION_13_14 = object : Migration(13, 14) {
            override fun migrate(connection: SQLiteConnection) {
                connection.execSQL("ALTER TABLE tabs ADD COLUMN artist_id INTEGER NOT NULL DEFAULT 0")
            }
        }

        private val MIGRATION_14_15 = object : Migration(14, 15) {
            override fun migrate(connection: SQLiteConnection) {
                // clear content column
                connection.execSQL("UPDATE tabs SET content = ''")
            }
        }

        private val MIGRATION_15_16 = object : Migration(15, 16) {
            override fun migrate(connection: SQLiteConnection) {
                // Create a new tabs table with the correct schema (new columns and column types)
                connection.execSQL("DROP TABLE IF EXISTS tabs_new")
                connection.execSQL("CREATE TABLE tabs_new (" +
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
                connection.execSQL("INSERT INTO tabs_new (" +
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

                // does nothing, since this table is dropped below; kept as the migration shipped
                connection.execSQL("UPDATE tabs SET content = ''")

                // ----------------------------------------------------------------

                // now update the playlist_entry table so tab_id is TEXT
                connection.execSQL("DROP TABLE IF EXISTS playlist_entry_new")
                connection.execSQL("CREATE TABLE playlist_entry_new (" +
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
                connection.execSQL("INSERT INTO playlist_entry_new (entry_id, playlist_id, tab_id, next_entry_id, prev_entry_id, date_added, transpose) " +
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
                connection.execSQL("DROP TABLE tabs;")
                // Rename the new table to the original table name"
                connection.execSQL("ALTER TABLE tabs_new RENAME TO tabs;")
                // Delete the old playlist_entry table
                connection.execSQL("DROP TABLE playlist_entry;")
                // Rename the new table to the original table name
                connection.execSQL("ALTER TABLE playlist_entry_new RENAME TO playlist_entry;")
            }
        }

        private val MIGRATION_16_17 = object : Migration(16, 17) {
            override fun migrate(connection: SQLiteConnection) {
                // per-tab display settings (zoom level and autoscroll speed)
                connection.execSQL("CREATE TABLE IF NOT EXISTS tab_settings (" +
                        " tab_id TEXT PRIMARY KEY NOT NULL," +
                        " font_size_sp REAL," +
                        " autoscroll_slider_position REAL" +
                        ")")
            }
        }

        private val MIGRATION_17_18 = object : Migration(17, 18) {
            override fun migrate(connection: SQLiteConnection) {
                // playlist sync for Tabs Lite Pro: an ID that's the same on every device, plus the
                // hash each playlist had when it was last in sync with the account
                connection.execSQL("ALTER TABLE playlist ADD COLUMN sync_id TEXT NOT NULL DEFAULT ''")
                connection.execSQL("UPDATE playlist SET sync_id = lower(hex(randomblob(16)))")
                connection.execSQL("UPDATE playlist SET sync_id = '${PlaylistSync.FAVORITES_SYNC_ID}' WHERE id = ${Playlist.FAVORITES_PLAYLIST_ID}")
                connection.execSQL("UPDATE playlist SET sync_id = '${Playlist.TOP_TABS_SYNC_ID}' WHERE id = ${Playlist.TOP_TABS_PLAYLIST_ID}")
                connection.execSQL("CREATE UNIQUE INDEX IF NOT EXISTS index_playlist_sync_id ON playlist (sync_id)")
                connection.execSQL("CREATE TABLE IF NOT EXISTS sync_state (" +
                        " sync_id TEXT NOT NULL," +
                        " last_synced_hash TEXT NOT NULL," +
                        " PRIMARY KEY(sync_id)" +
                        ")")
            }
        }

        private val MIGRATION_18_19 = object : Migration(18, 19) {
            override fun migrate(connection: SQLiteConnection) {
                // chord shapes are stored per tuning, so the same shape id can be stored for more
                // than one instrument and tuning; the stored ones are all in standard tuning
                connection.execSQL("CREATE TABLE chord_variation_new (id TEXT NOT NULL, chord_id TEXT NOT NULL, note_chord_markers TEXT NOT NULL, open_chord_markers TEXT NOT NULL, muted_chord_markers TEXT NOT NULL, bar_chord_markers TEXT NOT NULL, instrument TEXT NOT NULL, tuning TEXT NOT NULL, PRIMARY KEY(id, instrument, tuning))")
                connection.execSQL("INSERT INTO chord_variation_new SELECT id, chord_id, note_chord_markers, open_chord_markers, muted_chord_markers, bar_chord_markers, instrument, CASE instrument WHEN 'Ukulele' THEN 'G C E A' ELSE 'E A D G B E' END FROM chord_variation WHERE instrument IN ('Guitar', 'Ukulele')")
                connection.execSQL("DROP TABLE chord_variation")
                connection.execSQL("ALTER TABLE chord_variation_new RENAME TO chord_variation")
            }
        }

        private val MIGRATION_19_20 = object : Migration(19, 20) {
            override fun migrate(connection: SQLiteConnection) {
                // private tabs: who can read each one, and the shared playlists it can be read through
                connection.execSQL("ALTER TABLE tabs ADD COLUMN readers TEXT NOT NULL DEFAULT '[]'")
                connection.execSQL("ALTER TABLE tabs ADD COLUMN shared_via TEXT NOT NULL DEFAULT '[]'")
            }
        }

        private val MIGRATION_20_21 = object : Migration(20, 21) {
            override fun migrate(connection: SQLiteConnection) {
                // deleting a playlist used to leave its entries behind, which kept their tabs
                // downloading and counted them as in a playlist. Favorites and Popular are left
                // alone, since their rows are only created on launch.
                connection.execSQL(
                    "DELETE FROM playlist_entry WHERE playlist_id NOT IN (SELECT id FROM playlist) " +
                        "AND playlist_id NOT IN (${Playlist.FAVORITES_PLAYLIST_ID}, ${Playlist.TOP_TABS_PLAYLIST_ID})"
                )
            }
        }

        private val MIGRATION_21_22 = object : Migration(21, 22) {
            override fun migrate(connection: SQLiteConnection) {
                // a copy of what each playlist was when last synced, to merge edits made on both
                // sides against; existing sync states have none and merge without one
                connection.execSQL("ALTER TABLE sync_state ADD COLUMN last_synced_content TEXT")
                // the sync states of accounts this device switched away from, for when they return
                connection.execSQL(
                    "CREATE TABLE IF NOT EXISTS saved_sync_state (" +
                        "account_uid TEXT NOT NULL, sync_id TEXT NOT NULL, local_sync_id TEXT, " +
                        "last_synced_hash TEXT, last_synced_content TEXT, PRIMARY KEY(account_uid, sync_id))"
                )
            }
        }

        private val MIGRATION_22_23 = object : Migration(22, 23) {
            override fun migrate(connection: SQLiteConnection) {
                // unfinished tabs the user saved to carry on with later
                connection.execSQL("CREATE TABLE IF NOT EXISTS tab_draft (editor TEXT NOT NULL, draft TEXT NOT NULL, PRIMARY KEY(editor))")
            }
        }

        private val MIGRATION_23_24 = object : Migration(23, 24) {
            override fun migrate(connection: SQLiteConnection) {
                // downloaded tabs were all stored as novice and in standard tuning, whatever they
                // were. Blank means not known, and downloads the tab again when it's opened.
                connection.execSQL("UPDATE tabs SET tuning = '', difficulty = '' WHERE content != ''")
                // whether the account has accepted what was last sent to it, and what it had before
                connection.execSQL("ALTER TABLE sync_state ADD COLUMN is_unconfirmed INTEGER NOT NULL DEFAULT 0")
                connection.execSQL("ALTER TABLE sync_state ADD COLUMN confirmed_hash TEXT")
                connection.execSQL("ALTER TABLE sync_state ADD COLUMN confirmed_content TEXT")
            }
        }

        private val MIGRATION_24_25 = object : Migration(24, 25) {
            override fun migrate(connection: SQLiteConnection) {
                // Sync now waits for the account to accept each write before saving it as synced, so
                // nothing is unconfirmed any more. A write that was still unconfirmed goes back to
                // what the account last accepted (or to no sync state if it had none): if the
                // account did take it, the next sync finds both sides matching and marks it synced;
                // if not, the edit here is sent again or merged rather than undone.
                connection.execSQL(
                    "UPDATE sync_state SET last_synced_hash = confirmed_hash, last_synced_content = confirmed_content " +
                        "WHERE is_unconfirmed != 0 AND confirmed_hash IS NOT NULL"
                )
                connection.execSQL("DELETE FROM sync_state WHERE is_unconfirmed != 0 AND confirmed_hash IS NULL")
                // SQLite before 3.35 (Android 11 and older) can't drop columns
                connection.execSQL(
                    "CREATE TABLE sync_state_new (sync_id TEXT NOT NULL, last_synced_hash TEXT NOT NULL, " +
                        "last_synced_content TEXT, PRIMARY KEY(sync_id))"
                )
                connection.execSQL(
                    "INSERT INTO sync_state_new (sync_id, last_synced_hash, last_synced_content) " +
                        "SELECT sync_id, last_synced_hash, last_synced_content FROM sync_state"
                )
                connection.execSQL("DROP TABLE sync_state")
                connection.execSQL("ALTER TABLE sync_state_new RENAME TO sync_state")
            }
        }

        /**
         * Every migration from the first version to the current one. Each runs plain SQL on the
         * connection, so the same migrations work with Android's SQLite (Room's compatibility mode
         * passes them a connection over the framework database) and with a bundled SQLite driver.
         */
        val MIGRATIONS: Array<Migration> = arrayOf(
            MIGRATION_1_2, MIGRATION_2_3, MIGRATION_3_4, MIGRATION_4_5,
            MIGRATION_5_6, MIGRATION_6_7, MIGRATION_7_8, MIGRATION_8_9, MIGRATION_9_10,
            MIGRATION_10_11, MIGRATION_11_12, MIGRATION_12_13, MIGRATION_13_14,
            MIGRATION_14_15, MIGRATION_15_16, MIGRATION_16_17, MIGRATION_17_18, MIGRATION_18_19,
            MIGRATION_19_20, MIGRATION_20_21, MIGRATION_21_22, MIGRATION_22_23,
            MIGRATION_23_24, MIGRATION_24_25,
        )
    }
}

/**
 * Builds [AppDatabase] on platforms without reflection; Room's compiler writes the `actual`s
 */
@Suppress("KotlinNoActualForExpect")
expect object AppDatabaseConstructor : RoomDatabaseConstructor<AppDatabase> {
    override fun initialize(): AppDatabase
}
