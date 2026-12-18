package com.gbros.tabslite.data

import androidx.room.Room
import androidx.sqlite.driver.bundled.BundledSQLiteDriver
import kotlinx.cinterop.ExperimentalForeignApi
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.IO
import platform.Foundation.NSDocumentDirectory
import platform.Foundation.NSFileManager
import platform.Foundation.NSUserDomainMask

/** The app's database, saved as [DATABASE_NAME] in the app's Documents directory, on the bundled SQLite (BundledSQLiteDriver) */
fun AppDatabase.Companion.create(): AppDatabase =
    Room.databaseBuilder<AppDatabase>(name = "${documentsDirectory()}/$DATABASE_NAME")
        .setDriver(BundledSQLiteDriver())
        .setQueryCoroutineContext(Dispatchers.IO)
        .addMigrations(*AppDatabase.MIGRATIONS)
        .build()

/** The path of the app's Documents directory; throws if there isn't one */
@OptIn(ExperimentalForeignApi::class)
private fun documentsDirectory(): String {
    val url = NSFileManager.defaultManager.URLForDirectory(NSDocumentDirectory, NSUserDomainMask, null, true, null)
    return requireNotNull(url?.path) { "No Documents directory" }
}
