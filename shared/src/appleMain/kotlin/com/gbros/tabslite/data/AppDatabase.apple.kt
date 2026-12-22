package com.gbros.tabslite.data

import androidx.room.Room
import androidx.sqlite.driver.bundled.BundledSQLiteDriver
import kotlinx.cinterop.ExperimentalForeignApi
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.IO
import platform.Foundation.NSDocumentDirectory
import platform.Foundation.NSFileManager
import platform.Foundation.NSSearchPathDirectory
import platform.Foundation.NSUserDomainMask

/**
 * The app's database, saved as [DATABASE_NAME] in the app's [directory], on the bundled SQLite (BundledSQLiteDriver).
 * tvOS only lets apps write to NSCachesDirectory, which the system may empty while the app is closed.
 */
fun AppDatabase.Companion.create(directory: NSSearchPathDirectory = NSDocumentDirectory): AppDatabase =
    Room.databaseBuilder<AppDatabase>(name = "${pathOf(directory)}/$DATABASE_NAME")
        .setDriver(BundledSQLiteDriver())
        .setQueryCoroutineContext(Dispatchers.IO)
        .addMigrations(*AppDatabase.MIGRATIONS)
        .build()

/** The path of the app's [directory]; throws if there isn't one */
@OptIn(ExperimentalForeignApi::class)
private fun pathOf(directory: NSSearchPathDirectory): String {
    val url = NSFileManager.defaultManager.URLForDirectory(directory, NSUserDomainMask, null, true, null)
    return requireNotNull(url?.path) { "The app has no directory $directory" }
}
