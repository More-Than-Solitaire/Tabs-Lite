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
import com.gbros.tabslite.data.history.Play
import com.gbros.tabslite.data.note.DeviceNote
import com.gbros.tabslite.data.playlist.Playlist
import com.gbros.tabslite.data.playlist.PlaylistEntry
import com.gbros.tabslite.data.sync.PlaylistSync
import com.gbros.tabslite.data.sync.SavedSyncState
import com.gbros.tabslite.data.sync.SavedSearchSyncState
import com.gbros.tabslite.data.sync.SavedTagSyncState
import com.gbros.tabslite.data.sync.SearchSyncState
import com.gbros.tabslite.data.sync.SyncState
import com.gbros.tabslite.data.sync.TagSyncState
import com.gbros.tabslite.data.tab.ReviewResponse
import com.gbros.tabslite.data.tab.SuggestedFix
import com.gbros.tabslite.data.tab.Tab
import com.gbros.tabslite.data.tab.TabDraft
import com.gbros.tabslite.data.tab.TabSettings
import com.gbros.tabslite.data.tab.TabType
import com.gbros.tabslite.data.search.SavedSearch
import com.gbros.tabslite.data.tag.SongTag
import com.gbros.tabslite.data.tag.TaggedTab
import com.gbros.tabslite.utilities.AppLog
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonObject
import kotlin.time.Clock

/** File name of the app's database */
const val DATABASE_NAME = "local-tabs-db"

/** The app's Room database; each platform opens it with [MIGRATIONS] */
@Database(entities = [Tab::class, ChordVariation::class, Playlist::class, PlaylistEntry::class, Preference::class, SearchSuggestions::class, TabSettings::class, SyncState::class, SavedSyncState::class, TabDraft::class, ReviewResponse::class, SuggestedFix::class, Play::class, SongTag::class, TaggedTab::class, SavedSearch::class, TagSyncState::class, SavedTagSyncState::class, SearchSyncState::class, SavedSearchSyncState::class, DeviceNote::class], version = 38)
@TypeConverters(Converters::class)
@ConstructedBy(AppDatabaseConstructor::class)
abstract class AppDatabase : RoomDatabase() {
    /** The DAO for every table */
    abstract fun dataAccess(): DataAccess

    // The bulk writes below use multi-row statements instead of Room's list @Insert/@Update/@Upsert,
    // which run one statement per row. Sentry reports those startup writes as N+1 queries.

    /** Every column is written, so this has the same effect as Room's `@Upsert` */
    suspend fun upsertTabs(tabs: List<Tab>) {
        if (tabs.isEmpty()) return
        useWriterConnection { transactor ->
            transactor.immediateTransaction<Unit> {
                insertRows("tabs", Tab.COLUMNS, tabs.map { it.toBindArgs() }, "REPLACE")
            }
        }
    }

    /** Tabs that aren't in the database yet are inserted so they show up in the Popular list */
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
        /** The most bound parameters per statement, which is all older SQLite versions allow */
        private const val MAX_BOUND_PARAMETERS = 999


        /** Rows' values are in [columns] order; [conflict] is REPLACE, IGNORE or ABORT */
        private suspend fun PooledConnection.insertRows(table: String, columns: List<String>, rows: List<List<Any?>>, conflict: String) {
            val columnList = columns.joinToString(",") { "`$it`" }
            val row = columns.joinToString(",", prefix = "(", postfix = ")") { "?" }
            rows.chunked(MAX_BOUND_PARAMETERS / columns.size).forEach { chunk ->
                val values = List(chunk.size) { row }.joinToString(",")
                execute("INSERT OR $conflict INTO `$table` ($columnList) VALUES $values", chunk.flatten())
            }
        }

        /** Runs [sql] with [args] bound in order */
        private suspend fun PooledConnection.execute(sql: String, args: List<Any?> = emptyList()) {
            usePrepared(sql) { statement ->
                args.forEachIndexed { index, value -> statement.bindValue(index + 1, value) }
                statement.step()
            }
        }

        /** Binds [value] by its type; a value of any other type is bound as its `toString()` */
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
         * Databases created on a fresh install use AUTOINCREMENT for this table, which never reuses
         * an ID, so respect its sequence too.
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


        /** Adds the tabs table's `transposed` column */
        private val MIGRATION_1_2 = object : Migration(1, 2) {
            override fun migrate(connection: SQLiteConnection) {
                connection.execSQL("ALTER TABLE tabs ADD COLUMN transposed INTEGER NOT NULL DEFAULT 0")
            }
        }
        /** Drops the garden_plantings and plants tables */
        private val MIGRATION_2_3 = object : Migration(2, 3) {
            override fun migrate(connection: SQLiteConnection) {
                connection.execSQL("DROP TABLE garden_plantings")
                connection.execSQL("DROP TABLE plants")
            }
        }
        /** Recreates chord_variation, empty, with its markers in one `chord_markers` column */
        private val MIGRATION_3_4 = object : Migration(3, 4) {
            override fun migrate(connection: SQLiteConnection) {
                connection.execSQL("DROP TABLE chord_variation")
                connection.execSQL("CREATE TABLE IF NOT EXISTS chord_variation (id TEXT NOT NULL, chord_id TEXT NOT NULL, chord_markers TEXT NOT NULL, PRIMARY KEY(id))")
            }
        }
        /** Recreates chord_variation, empty, with a column per kind of marker */
        private val MIGRATION_4_5 = object : Migration(4, 5) {
            override fun migrate(connection: SQLiteConnection) {
                connection.execSQL("DROP TABLE chord_variation")
                connection.execSQL("CREATE TABLE IF NOT EXISTS chord_variation (id TEXT NOT NULL, chord_id TEXT NOT NULL, note_chord_markers TEXT NOT NULL, open_chord_markers TEXT NOT NULL, muted_chord_markers TEXT NOT NULL, bar_chord_markers TEXT NOT NULL, PRIMARY KEY(id))")
            }
        }
        /** Adds the tabs table's `favorite_time` column */
        private val MIGRATION_5_6 = object : Migration(5, 6) {
            override fun migrate(connection: SQLiteConnection) {
                connection.execSQL("ALTER TABLE tabs ADD COLUMN favorite_time INTEGER DEFAULT NULL")
            }
        }
        /** Creates the playlist and playlist_entry tables */
        private val MIGRATION_6_7 = object : Migration(6, 7) {
            override fun migrate(connection: SQLiteConnection) {
                connection.execSQL("CREATE TABLE IF NOT EXISTS playlist (id INTEGER NOT NULL, user_created INTEGER NOT NULL, title TEXT NOT NULL, date_created INTEGER NOT NULL, date_modified INTEGER NOT NULL, description TEXT NOT NULL, PRIMARY KEY(id))")
                connection.execSQL("CREATE TABLE IF NOT EXISTS playlist_entry (id INTEGER NOT NULL, playlist_id INTEGER NOT NULL, tab_id INTEGER NOT NULL, next_entry_id INTEGER, prev_entry_id INTEGER, date_added INTEGER NOT NULL, transpose INTEGER NOT NULL, PRIMARY KEY(id))")
            }
        }
        /** Copies the favorite tabs into playlist entries of the Favorites playlist (ID -1) */
        private val MIGRATION_7_8 = object : Migration(7, 8) {
            // Favorites from before version 6 have no favorite_time, and date_added can't be null
            override fun migrate(connection: SQLiteConnection) {
                connection.execSQL("INSERT INTO playlist_entry (playlist_id, tab_id, next_entry_id, prev_entry_id, date_added, transpose) SELECT -1, id, NULL, NULL, IFNULL(favorite_time, 0), transposed FROM tabs WHERE favorite IS 1")
            }
        }
        /** Renames playlist_entry's `id` to `entry_id` */
        private val MIGRATION_8_9 = object : Migration(8, 9) {
            override fun migrate(connection: SQLiteConnection) {
                connection.execSQL("CREATE TABLE IF NOT EXISTS playlist_entry_new (entry_id INTEGER NOT NULL, playlist_id INTEGER NOT NULL, tab_id INTEGER NOT NULL, next_entry_id INTEGER, prev_entry_id INTEGER, date_added INTEGER NOT NULL, transpose INTEGER NOT NULL, PRIMARY KEY(entry_id))")

                connection.execSQL("INSERT INTO playlist_entry_new (entry_id, playlist_id, tab_id, next_entry_id, prev_entry_id, date_added, transpose) SELECT id, playlist_id, tab_id, next_entry_id, prev_entry_id, date_added, transpose FROM playlist_entry")

                connection.execSQL("DROP TABLE playlist_entry")

                connection.execSQL("ALTER TABLE playlist_entry_new RENAME TO playlist_entry")
            }
        }
        /** Rebuilds tabs without the favorite, favorite_time and transposed columns */
        private val MIGRATION_9_10 = object : Migration(9, 10) {
            override fun migrate(connection: SQLiteConnection) {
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

                connection.execSQL("INSERT INTO tabs_new SELECT " +
                        "id, song_id, song_name, artist_name, type, part, version, votes, rating, date, status, " +
                        "preset_id, tab_access_type, tp_version, tonality_name, version_description, verified, " +
                        "recording_is_acoustic, recording_tonality_name, recording_performance, recording_artists, " +
                        "num_versions, recommended, user_rating, difficulty, tuning, capo, url_web, strumming, " +
                        "videos_count, pro_brother, contributor_user_id, contributor_user_name, content " +
                        "FROM tabs"
                )

                connection.execSQL("DROP TABLE tabs")

                connection.execSQL("ALTER TABLE tabs_new RENAME TO tabs")
            }
        }
        /** Creates the preferences table */
        private val MIGRATION_10_11 = object : Migration(10, 11) {
            override fun migrate(connection: SQLiteConnection) {
                connection.execSQL("CREATE TABLE preferences (name TEXT PRIMARY KEY NOT NULL, value TEXT NOT NULL)")
            }
        }
        /** Creates the search_suggestions table */
        private val MIGRATION_11_12 = object : Migration(11, 12) {
            override fun migrate(connection: SQLiteConnection) {
                connection.execSQL("CREATE TABLE search_suggestions (query TEXT PRIMARY KEY NOT NULL, suggested_searches TEXT NOT NULL)")
            }
        }
        /** Adds chord_variation's `instrument` column, set to Guitar */
        private val MIGRATION_12_13 = object : Migration(12, 13) {
            override fun migrate(connection: SQLiteConnection) {
                connection.execSQL("ALTER TABLE chord_variation ADD COLUMN instrument TEXT NOT NULL DEFAULT 'Guitar'")
            }
        }
        /** Adds the tabs table's `artist_id` column */
        private val MIGRATION_13_14 = object : Migration(13, 14) {
            override fun migrate(connection: SQLiteConnection) {
                connection.execSQL("ALTER TABLE tabs ADD COLUMN artist_id INTEGER NOT NULL DEFAULT 0")
            }
        }

        /** Clears the content of every tab */
        private val MIGRATION_14_15 = object : Migration(14, 15) {
            override fun migrate(connection: SQLiteConnection) {
                connection.execSQL("UPDATE tabs SET content = ''")
            }
        }

        /** Rebuilds tabs and playlist_entry with text tab, song and artist IDs: the old numbers prefixed with `7567-` */
        private val MIGRATION_15_16 = object : Migration(15, 16) {
            override fun migrate(connection: SQLiteConnection) {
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

                connection.execSQL("DROP TABLE IF EXISTS playlist_entry_new")
                connection.execSQL("CREATE TABLE playlist_entry_new (" +
                        " entry_id INTEGER NOT NULL," +
                        " playlist_id INTEGER NOT NULL," +
                        " tab_id TEXT NOT NULL, " +
                        " next_entry_id INTEGER," +
                        " prev_entry_id INTEGER," +
                        " date_added INTEGER NOT NULL," +
                        " transpose INTEGER NOT NULL," +
                        " PRIMARY KEY(entry_id)" +
                        ");")

                connection.execSQL("INSERT INTO playlist_entry_new (entry_id, playlist_id, tab_id, next_entry_id, prev_entry_id, date_added, transpose) " +
                        "SELECT" +
                        " entry_id," +
                        " playlist_id," +
                        " '7567-' || CAST(tab_id AS TEXT)," +
                        " next_entry_id," +
                        " prev_entry_id," +
                        " date_added," +
                        " transpose " +
                        "FROM playlist_entry;")


                connection.execSQL("DROP TABLE tabs;")
                connection.execSQL("ALTER TABLE tabs_new RENAME TO tabs;")
                connection.execSQL("DROP TABLE playlist_entry;")
                connection.execSQL("ALTER TABLE playlist_entry_new RENAME TO playlist_entry;")
            }
        }

        /** Creates the tab_settings table */
        private val MIGRATION_16_17 = object : Migration(16, 17) {
            override fun migrate(connection: SQLiteConnection) {
                connection.execSQL("CREATE TABLE IF NOT EXISTS tab_settings (" +
                        " tab_id TEXT PRIMARY KEY NOT NULL," +
                        " font_size_sp REAL," +
                        " autoscroll_slider_position REAL" +
                        ")")
            }
        }

        /** Gives every playlist a `sync_id` and creates the sync_state table */
        private val MIGRATION_17_18 = object : Migration(17, 18) {
            override fun migrate(connection: SQLiteConnection) {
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

        /** Rebuilds chord_variation keyed by shape, instrument and tuning, keeping only guitar and ukulele shapes */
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

        /** Adds the tabs table's `readers` and `shared_via` columns */
        private val MIGRATION_19_20 = object : Migration(19, 20) {
            override fun migrate(connection: SQLiteConnection) {
                connection.execSQL("ALTER TABLE tabs ADD COLUMN readers TEXT NOT NULL DEFAULT '[]'")
                connection.execSQL("ALTER TABLE tabs ADD COLUMN shared_via TEXT NOT NULL DEFAULT '[]'")
            }
        }

        /** Deletes the entries of playlists that no longer exist, other than Favorites and Popular */
        private val MIGRATION_20_21 = object : Migration(20, 21) {
            override fun migrate(connection: SQLiteConnection) {
                // deleting a playlist used to leave its entries behind. Favorites and Popular are
                // left alone, since their rows are only created on launch.
                connection.execSQL(
                    "DELETE FROM playlist_entry WHERE playlist_id NOT IN (SELECT id FROM playlist) " +
                        "AND playlist_id NOT IN (${Playlist.FAVORITES_PLAYLIST_ID}, ${Playlist.TOP_TABS_PLAYLIST_ID})"
                )
            }
        }

        /** Adds sync_state's `last_synced_content` column and creates the saved_sync_state table */
        private val MIGRATION_21_22 = object : Migration(21, 22) {
            override fun migrate(connection: SQLiteConnection) {
                connection.execSQL("ALTER TABLE sync_state ADD COLUMN last_synced_content TEXT")
                connection.execSQL(
                    "CREATE TABLE IF NOT EXISTS saved_sync_state (" +
                        "account_uid TEXT NOT NULL, sync_id TEXT NOT NULL, local_sync_id TEXT, " +
                        "last_synced_hash TEXT, last_synced_content TEXT, PRIMARY KEY(account_uid, sync_id))"
                )
            }
        }

        /** Creates the tab_draft table */
        private val MIGRATION_22_23 = object : Migration(22, 23) {
            override fun migrate(connection: SQLiteConnection) {
                connection.execSQL("CREATE TABLE IF NOT EXISTS tab_draft (editor TEXT NOT NULL, draft TEXT NOT NULL, PRIMARY KEY(editor))")
            }
        }

        /** Blanks downloaded tabs' tuning and difficulty, and adds sync_state's confirmation columns */
        private val MIGRATION_23_24 = object : Migration(23, 24) {
            override fun migrate(connection: SQLiteConnection) {
                // downloaded tabs were all stored as novice and in standard tuning, whatever they
                // were. Blank means not known, and downloads the tab again when it's opened.
                connection.execSQL("UPDATE tabs SET tuning = '', difficulty = '' WHERE content != ''")
                connection.execSQL("ALTER TABLE sync_state ADD COLUMN is_unconfirmed INTEGER NOT NULL DEFAULT 0")
                connection.execSQL("ALTER TABLE sync_state ADD COLUMN confirmed_hash TEXT")
                connection.execSQL("ALTER TABLE sync_state ADD COLUMN confirmed_content TEXT")
            }
        }

        /** Reverts or deletes unconfirmed sync states, then rebuilds sync_state without its confirmation columns */
        private val MIGRATION_24_25 = object : Migration(24, 25) {
            override fun migrate(connection: SQLiteConnection) {
                // An unconfirmed write goes back to what the account last accepted, so if the account
                // didn't take it, the edit here is sent again or merged rather than undone
                connection.execSQL(
                    "UPDATE sync_state SET last_synced_hash = confirmed_hash, last_synced_content = confirmed_content " +
                        "WHERE is_unconfirmed != 0 AND confirmed_hash IS NOT NULL"
                )
                connection.execSQL("DELETE FROM sync_state WHERE is_unconfirmed != 0 AND confirmed_hash IS NULL")
                // SQLite before 3.35 can't drop columns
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

        /** Adds tabs' instrument column and splits the old combined types ("Ukulele Chords") into a type and an instrument */
        private val MIGRATION_25_26 = object : Migration(25, 26) {
            override fun migrate(connection: SQLiteConnection) {
                connection.execSQL("ALTER TABLE tabs ADD COLUMN instrument TEXT NOT NULL DEFAULT ''")
                // the same mapping as TabType.split, so cached tabs group with ones downloaded in the new shape
                for (kind in TabType.entries.filter { it.instrument != null }) {
                    connection.execSQL("UPDATE tabs SET type = '${kind.form}', instrument = '${kind.instrument}' WHERE type = '${kind.serverName}' COLLATE NOCASE")
                }
            }
        }

        /** The settings 4.0.1 to 4.2.0 stored on every launch, which later versions only store once they're changed */
        private val SETTINGS_OLD_VERSIONS_STORED = listOf("FAVORITES_SORT", "POPULAR_SORT", "PLAYLIST_SORT", "AUTOSCROLL_DELAY", "INSTRUMENT", "USE_FLATS", "APP_THEME", "PIN_CHORDS")

        /**
         * On a device that had 4.2.0 or older, lists its saved tabs with no author in [Preference.OLD_TABS_TO_CLAIM]. Noted
         * here, once, so tabs opened or saved later aren't claimed; ones only cached from a song's versions are left out.
         */
        private val MIGRATION_26_27 = object : Migration(26, 27) {
            override fun migrate(connection: SQLiteConnection) {
                connection.execSQL(
                    "INSERT OR REPLACE INTO preferences (name, value) SELECT '${Preference.OLD_TABS_TO_CLAIM}', ids FROM (" +
                        "SELECT group_concat(id, ',') AS ids FROM tabs WHERE contributor_user_id = '${Tab.NO_AUTHOR}' AND content != '' " +
                        "AND id NOT LIKE '${Tab.UG_ID_PREFIX}%' AND (status = '${Tab.STATUS_PENDING}' OR (status = '${Tab.STATUS_APPROVED}' " +
                        "AND id IN (SELECT tab_id FROM playlist_entry WHERE playlist_id != ${Playlist.TOP_TABS_PLAYLIST_ID})))" +
                        ") WHERE ids IS NOT NULL AND (SELECT COUNT(*) FROM preferences WHERE name IN " +
                        "(${SETTINGS_OLD_VERSIONS_STORED.joinToString { "'$it'" }})) = ${SETTINGS_OLD_VERSIONS_STORED.size}"
                )
            }
        }

        /** Adds the moderators' answers */
        private val MIGRATION_27_28 = object : Migration(27, 28) {
            override fun migrate(connection: SQLiteConnection) {
                connection.execSQL(
                    "CREATE TABLE IF NOT EXISTS review_response (tab_id TEXT NOT NULL, account_uid TEXT NOT NULL, is_fix INTEGER NOT NULL, " +
                        "is_approved INTEGER NOT NULL, reason TEXT NOT NULL, reviewed_at INTEGER NOT NULL, is_read INTEGER NOT NULL, " +
                        "song_name TEXT NOT NULL, artist_name TEXT NOT NULL, fix_tab_id TEXT, fix_content TEXT, fix_version_description TEXT, " +
                        "fix_difficulty TEXT, fix_tuning TEXT, fix_capo INTEGER, fix_summary TEXT, PRIMARY KEY(tab_id))"
                )
            }
        }

        /** Adds the fixes accounts suggested that are waiting for review */
        private val MIGRATION_28_29 = object : Migration(28, 29) {
            override fun migrate(connection: SQLiteConnection) {
                connection.execSQL(
                    "CREATE TABLE IF NOT EXISTS suggested_fix (tab_id TEXT NOT NULL, uid TEXT NOT NULL, content TEXT NOT NULL, " +
                        "version_description TEXT NOT NULL, difficulty TEXT NOT NULL, tuning TEXT NOT NULL, capo INTEGER NOT NULL, " +
                        "PRIMARY KEY(tab_id, uid))"
                )
            }
        }

        /** Adds whether a person still has to decide about a tab or fix */
        private val MIGRATION_29_30 = object : Migration(29, 30) {
            override fun migrate(connection: SQLiteConnection) {
                connection.execSQL("ALTER TABLE review_response ADD COLUMN is_escalated INTEGER NOT NULL DEFAULT 0")
            }
        }

        /** Adds what lists of drafts show, read from inside each draft; when they were last edited isn't known */
        private val MIGRATION_30_31 = object : Migration(30, 31) {
            override fun migrate(connection: SQLiteConnection) {
                connection.execSQL("ALTER TABLE tab_draft ADD COLUMN song_id TEXT")
                for (column in listOf("song_name", "artist_name", "first_line")) {
                    connection.execSQL("ALTER TABLE tab_draft ADD COLUMN $column TEXT NOT NULL DEFAULT ''")
                }
                connection.execSQL("ALTER TABLE tab_draft ADD COLUMN edited_at INTEGER")

                val editors = connection.prepare("SELECT editor FROM tab_draft").use { rows ->
                    buildList { while (rows.step()) add(rows.getText(0)) }
                }
                for (editor in editors) {
                    // a draft that can't be read is still listed, and nothing it has is lost
                    val saved = try {
                        val draft = connection.prepare("SELECT draft FROM tab_draft WHERE editor = ?").use { row ->
                            row.bindText(1, editor)
                            row.step()
                            Json.parseToJsonElement(row.getText(0)).jsonObject
                        }
                        val editing = draft["editing"]?.jsonObject
                        listOf(
                            editing.string("songId"),
                            draft.string("songName").orEmpty(),
                            draft.string("artistName").orEmpty(),
                            TabDraft.firstLineOf(editing.string("content").orEmpty()),
                        )
                    } catch (ex: Exception) {
                        AppLog.w("AppDatabase", "Couldn't read a saved draft while upgrading", ex)
                        continue
                    }
                    connection.prepare("UPDATE tab_draft SET song_id = ?, song_name = ?, artist_name = ?, first_line = ? WHERE editor = ?").use { update ->
                        (saved + editor).forEachIndexed { index, value -> update.bindValue(index + 1, value) }
                        update.step()
                    }
                }
            }
        }

        /** Adds the play history, which starts empty */
        private val MIGRATION_31_32 = object : Migration(31, 32) {
            override fun migrate(connection: SQLiteConnection) {
                connection.execSQL(
                    "CREATE TABLE IF NOT EXISTS play_history (id INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, " +
                        "tab_id TEXT NOT NULL, opened_at INTEGER NOT NULL, played_at INTEGER)"
                )
                connection.execSQL("CREATE INDEX IF NOT EXISTS index_play_history_tab_id ON play_history (tab_id)")
            }
        }

        /** Adds the user's tags for songs */
        private val MIGRATION_32_33 = object : Migration(32, 33) {
            override fun migrate(connection: SQLiteConnection) {
                connection.execSQL(
                    "CREATE TABLE IF NOT EXISTS tag (id INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, name TEXT NOT NULL, sync_id TEXT NOT NULL, " +
                        "date_created INTEGER NOT NULL)"
                )
                connection.execSQL("CREATE UNIQUE INDEX IF NOT EXISTS index_tag_sync_id ON tag (sync_id)")
                connection.execSQL("CREATE TABLE IF NOT EXISTS tab_tag (tag_id INTEGER NOT NULL, tab_id TEXT NOT NULL, date_added INTEGER NOT NULL, PRIMARY KEY(tag_id, tab_id))")
                connection.execSQL("CREATE INDEX IF NOT EXISTS index_tab_tag_tab_id ON tab_tag (tab_id)")
            }
        }

        /** Adds the tables that sync the user's tags */
        private val MIGRATION_33_34 = object : Migration(33, 34) {
            override fun migrate(connection: SQLiteConnection) {
                connection.execSQL("CREATE TABLE IF NOT EXISTS tag_sync_state (sync_id TEXT NOT NULL, last_synced_hash TEXT NOT NULL, last_synced_content TEXT, PRIMARY KEY(sync_id))")
                connection.execSQL(
                    "CREATE TABLE IF NOT EXISTS saved_tag_sync_state (account_uid TEXT NOT NULL, sync_id TEXT NOT NULL, local_sync_id TEXT, " +
                        "last_synced_hash TEXT, last_synced_content TEXT, PRIMARY KEY(account_uid, sync_id))"
                )
            }
        }

        /** The color of each of the user's tags */
        private val MIGRATION_34_35 = object : Migration(34, 35) {
            override fun migrate(connection: SQLiteConnection) {
                connection.execSQL("ALTER TABLE tag ADD COLUMN color TEXT NOT NULL DEFAULT '#0090FF'")
            }
        }

        /** Adds saved searches */
        private val MIGRATION_35_36 = object : Migration(35, 36) {
            override fun migrate(connection: SQLiteConnection) {
                connection.execSQL(
                    "CREATE TABLE IF NOT EXISTS saved_search (id INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, sync_id TEXT NOT NULL, name TEXT, " +
                        "search_query TEXT NOT NULL, kinds TEXT NOT NULL, tags TEXT NOT NULL, recent TEXT, date_created INTEGER NOT NULL, date_modified INTEGER NOT NULL)"
                )
                connection.execSQL("CREATE UNIQUE INDEX IF NOT EXISTS index_saved_search_sync_id ON saved_search (sync_id)")
            }
        }

        /** Adds the tables that sync the saved searches */
        private val MIGRATION_36_37 = object : Migration(36, 37) {
            override fun migrate(connection: SQLiteConnection) {
                connection.execSQL("CREATE TABLE IF NOT EXISTS search_sync_state (sync_id TEXT NOT NULL, last_synced_hash TEXT NOT NULL, last_synced_content TEXT, PRIMARY KEY(sync_id))")
                connection.execSQL(
                    "CREATE TABLE IF NOT EXISTS saved_search_sync_state (account_uid TEXT NOT NULL, sync_id TEXT NOT NULL, local_sync_id TEXT, " +
                        "last_synced_hash TEXT, last_synced_content TEXT, PRIMARY KEY(account_uid, sync_id))"
                )
            }
        }

        /** Adds the notes written without an account */
        private val MIGRATION_37_38 = object : Migration(37, 38) {
            override fun migrate(connection: SQLiteConnection) {
                connection.execSQL("CREATE TABLE IF NOT EXISTS device_note (tab_id TEXT NOT NULL, text TEXT NOT NULL, PRIMARY KEY(tab_id))")
            }
        }

        /** The text in this JSON object's field [name]; null if it has none, or there's no object */
        private fun JsonObject?.string(name: String): String? = (this?.get(name) as? JsonPrimitive)?.contentOrNull

        /**
         * Each runs plain SQL on the connection, so the same migrations work with Android's SQLite
         * and with a bundled SQLite driver.
         */
        val MIGRATIONS: Array<Migration> = arrayOf(
            MIGRATION_1_2, MIGRATION_2_3, MIGRATION_3_4, MIGRATION_4_5,
            MIGRATION_5_6, MIGRATION_6_7, MIGRATION_7_8, MIGRATION_8_9, MIGRATION_9_10,
            MIGRATION_10_11, MIGRATION_11_12, MIGRATION_12_13, MIGRATION_13_14,
            MIGRATION_14_15, MIGRATION_15_16, MIGRATION_16_17, MIGRATION_17_18, MIGRATION_18_19,
            MIGRATION_19_20, MIGRATION_20_21, MIGRATION_21_22, MIGRATION_22_23,
            MIGRATION_23_24, MIGRATION_24_25, MIGRATION_25_26, MIGRATION_26_27, MIGRATION_27_28, MIGRATION_28_29,
            MIGRATION_29_30, MIGRATION_30_31, MIGRATION_31_32, MIGRATION_32_33, MIGRATION_33_34, MIGRATION_34_35, MIGRATION_35_36,
            MIGRATION_36_37, MIGRATION_37_38,
        )
    }
}

/** Room's compiler writes the `actual`s */
@Suppress("KotlinNoActualForExpect")
expect object AppDatabaseConstructor : RoomDatabaseConstructor<AppDatabase> {
    override fun initialize(): AppDatabase
}
