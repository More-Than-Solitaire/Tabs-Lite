package com.gbros.tabslite.data

import android.content.Context
import androidx.room.Room
import java.io.File
import java.util.concurrent.Callable
import kotlin.concurrent.Volatile

// Android's database is opened without a SQLiteDriver, so Room keeps using the framework's
// SQLiteOpenHelper on the same file (local-tabs-db) as before the shared module. The migrations
// still run (Room hands them a connection over that database), and copySavedData can use the open
// helper directly.

@Volatile private var instance: AppDatabase? = null

/**
 * The app's database, saved in the app's databases folder as [DATABASE_NAME]
 */
fun AppDatabase.Companion.getInstance(context: Context): AppDatabase {
    return instance ?: synchronized(AppDatabase::class) {
        instance ?: Room.databaseBuilder(context, AppDatabase::class.java, DATABASE_NAME)
            .addMigrations(*AppDatabase.MIGRATIONS)
            .build()
            .also { instance = it }
    }
}

/**
 * A new, empty database that only lives in memory, for when the device storage is too full to
 * open the saved one. Nothing written to it is saved. Fill it with [copySavedData].
 */
fun AppDatabase.Companion.inMemory(context: Context): AppDatabase = Room.inMemoryDatabaseBuilder(context, AppDatabase::class.java).build()

/**
 * Copy the playlists, their tabs and the settings saved in the database file [file] into this
 * (in-memory, see [inMemory]) database, reading the file without changing it. Screens watching
 * this database update once it's done.
 *
 * @return how many rows were copied
 */
fun AppDatabase.copySavedData(file: File): Int {
    if (!file.exists()) return 0
    // through Room's transaction, so it tells the screens' queries the tables changed
    return runInTransaction(Callable { SavedDataCopy.copy(file, openHelper.writableDatabase) })
}
