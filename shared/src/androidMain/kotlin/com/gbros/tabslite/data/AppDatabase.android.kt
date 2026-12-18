package com.gbros.tabslite.data

import android.content.Context
import androidx.room.Room
import java.io.File
import java.util.concurrent.Callable
import kotlin.concurrent.Volatile

// Opened without a SQLiteDriver, so Room keeps using the framework's SQLiteOpenHelper on the same
// file as before the shared module, and copySavedData can use the open helper directly.

/** The database [getInstance] opened, or null before it first runs */
@Volatile private var instance: AppDatabase? = null

/** The app's database, saved in the app's databases folder as [DATABASE_NAME]; one per process */
fun AppDatabase.Companion.getInstance(context: Context): AppDatabase {
    return instance ?: synchronized(AppDatabase::class) {
        instance ?: Room.databaseBuilder(context, AppDatabase::class.java, DATABASE_NAME)
            .addMigrations(*AppDatabase.MIGRATIONS)
            .build()
            .also { instance = it }
    }
}

/** For when the device storage is too full to open the saved database. Fill it with [copySavedData]. */
fun AppDatabase.Companion.inMemory(context: Context): AppDatabase = Room.inMemoryDatabaseBuilder(context, AppDatabase::class.java).build()

/** Into this [inMemory] database; returns how many rows were copied. */
fun AppDatabase.copySavedData(file: File): Int {
    if (!file.exists()) return 0
    // through Room's transaction, so it tells the screens' queries the tables changed
    return runInTransaction(Callable { SavedDataCopy.copy(file, openHelper.writableDatabase) })
}
