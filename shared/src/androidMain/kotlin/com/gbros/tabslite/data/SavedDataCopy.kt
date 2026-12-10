package com.gbros.tabslite.data

import android.content.ContentValues
import android.database.Cursor
import android.database.sqlite.SQLiteDatabase
import com.gbros.tabslite.utilities.AppLog
import androidx.sqlite.db.SupportSQLiteDatabase
import com.gbros.tabslite.utilities.TAG
import java.io.File

/**
 * Copies what's saved in the app's database into another (in-memory) one, for when the device
 * storage is too full to open the saved database normally (see [AppDatabase.Companion.inMemory]).
 */
internal object SavedDataCopy {
    /**
     * The tables copied, each with a filter on the rows copied (null for all of them). Tabs that
     * aren't in a playlist are left out, since they're only a cache; so are sync state (sync is off
     * while storage is full) and search suggestions.
     */
    private val TABLES = listOf(
        "preferences" to null,
        "playlist" to null,
        "playlist_entry" to null,
        "tabs" to "id IN (SELECT tab_id FROM playlist_entry)",
        "tab_settings" to null,
        "chord_variation" to null,
    )

    /**
     * Open the saved database at [file] read-only, without creating or changing any file if it can
     * help it, and copy its tables into [destination]. Columns only one side has are skipped, so an
     * older saved database (one that couldn't be migrated because storage is full) copies too.
     *
     * @return how many rows were copied
     */
    fun copy(file: File, destination: SupportSQLiteDatabase): Int {
        openReadOnly(file).use { source ->
            var rows = 0
            for ((table, filter) in TABLES) {
                rows += try {
                    copyTable(source, destination, table, filter)
                } catch (ex: Exception) {
                    // e.g. a table an older saved database doesn't have yet
                    AppLog.w(TAG, "Couldn't copy the saved $table table: ${ex.message}", ex)
                    0
                }
            }
            return rows
        }
    }

    /**
     * The saved database, opened read-only. A WAL database normally needs its -shm file created,
     * which can fail on a full disk; then it's opened as immutable, which reads the database file
     * alone (changes still in the -wal file, if the app didn't close cleanly, are missed).
     */
    private fun openReadOnly(file: File): SQLiteDatabase {
        val flags = SQLiteDatabase.OPEN_READONLY or SQLiteDatabase.NO_LOCALIZED_COLLATORS
        return try {
            SQLiteDatabase.openDatabase(file.path, null, flags).also {
                // opening is lazy about the -shm file; reading makes sure it worked
                it.rawQuery("SELECT count(*) FROM sqlite_master", null).use { cursor -> cursor.moveToFirst() }
            }
        } catch (ex: Exception) {
            AppLog.w(TAG, "Couldn't open the saved database read-only (${ex.message}); opening it as immutable", ex)
            SQLiteDatabase.openDatabase("file:${file.path}?immutable=1", null, flags)
        }
    }

    private fun copyTable(source: SQLiteDatabase, destination: SupportSQLiteDatabase, table: String, filter: String?): Int {
        val sourceColumns = columns(source.rawQuery("PRAGMA table_info(`$table`)", null))
        val destinationColumns = columns(destination.query("PRAGMA table_info(`$table`)"))
        val shared = sourceColumns.filter { it in destinationColumns }
        if (shared.isEmpty()) return 0

        val select = "SELECT ${shared.joinToString { "`$it`" }} FROM `$table`" + (filter?.let { " WHERE $it" } ?: "")
        var rows = 0
        source.rawQuery(select, null).use { cursor ->
            while (cursor.moveToNext()) {
                val values = ContentValues(shared.size)
                shared.forEachIndexed { index, column ->
                    when (cursor.getType(index)) {
                        Cursor.FIELD_TYPE_NULL -> values.putNull(column)
                        Cursor.FIELD_TYPE_INTEGER -> values.put(column, cursor.getLong(index))
                        Cursor.FIELD_TYPE_FLOAT -> values.put(column, cursor.getDouble(index))
                        Cursor.FIELD_TYPE_BLOB -> values.put(column, cursor.getBlob(index))
                        else -> values.put(column, cursor.getString(index))
                    }
                }
                // replace, so what was saved wins over the default rows inserted on startup
                destination.insert(table, SQLiteDatabase.CONFLICT_REPLACE, values)
                rows++
            }
        }
        return rows
    }

    private fun columns(tableInfo: Cursor): List<String> = tableInfo.use { cursor ->
        val name = cursor.getColumnIndexOrThrow("name")
        buildList { while (cursor.moveToNext()) add(cursor.getString(name)) }
    }
}
