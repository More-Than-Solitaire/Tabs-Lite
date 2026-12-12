package com.gbros.tabslite

import android.app.backup.BackupAgent
import android.app.backup.BackupDataInput
import android.app.backup.BackupDataOutput
import android.app.backup.FullBackupDataOutput
import android.content.Context
import android.database.sqlite.SQLiteDatabase
import android.database.sqlite.SQLiteException
import android.os.ParcelFileDescriptor
import com.gbros.tabslite.data.DATABASE_NAME
import com.gbros.tabslite.data.Preference
import com.gbros.tabslite.utilities.AppLog
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.io.IOException

/**
 * Auto Backup for the app (`fullBackupOnly`). The backup holds only a snapshot of the database,
 * which has the playlists, favorites, settings and downloaded tabs; `res/xml/data_extraction_rules.xml`
 * and `backup_rules.xml` include just the snapshot's folder, so caches (Firestore's, Sentry's) and
 * what belongs to this install (Firebase Auth's session, install IDs, the microphone permission
 * state) stay out, and the backup stays under Auto Backup's 25 MB limit.
 *
 * Android may run this in the app's own process while the database is open, so the database and its
 * write-ahead log are copied together while holding the write lock ([snapshotDatabase]); copying
 * the live files one after the other could pair a log with a database from a different moment.
 * A restore moves the snapshot's files to where the database goes ([moveRestoredDatabaseFile]),
 * writes the database itself from backups made before snapshots ([writeRestoredFile]), and
 * leaves a marker, so the app forgets the old install's rows when it starts
 * ([forgetOldInstallIfRestored]). (Android doesn't call [onRestoreFinished] after a full-data
 * restore, so that can't be used.)
 */
class TabsLiteBackupAgent : BackupAgent() {
    // key/value backup isn't used (fullBackupOnly)
    override fun onBackup(oldState: ParcelFileDescriptor?, data: BackupDataOutput?, newState: ParcelFileDescriptor?) = Unit

    override fun onRestore(data: BackupDataInput?, appVersionCode: Int, newState: ParcelFileDescriptor?) = Unit

    override fun onFullBackup(data: FullBackupDataOutput) {
        // throws if the snapshot can't be made, so the backup fails and the last one is kept
        // instead of being replaced with an empty one
        snapshotDatabase(this)
        try {
            super.onFullBackup(data) // backs up the snapshot, following the XML rules
        } finally {
            snapshotDir(this).deleteRecursively()
        }
    }

    override fun onRestoreFile(data: ParcelFileDescriptor, size: Long, destination: File, type: Int, mode: Long, mtime: Long) {
        markRestored(this)
        if (type == TYPE_FILE && isOldLayoutDatabaseFile(this, destination)) {
            // a backup made before snapshots (or a transfer from a phone that hasn't updated) has the
            // database itself, which BackupAgent would drop since the rules don't include it any more
            writeRestoredFile(data, size, destination)
            return
        }
        // written where it came from (BackupAgent drops files the rules don't include), then moved
        super.onRestoreFile(data, size, destination, type, mode, mtime)
        moveRestoredDatabaseFile(this, destination)
    }
}

/**
 * The folder the database is copied to for a backup, which is the only thing the backup rules
 * include (`files/database-backup/`). It only exists while a backup runs.
 */
internal fun snapshotDir(context: Context): File = File(context.filesDir, SNAPSHOT_DIR)

/**
 * Copies the database and its write-ahead log to [snapshotDir], holding the write lock so the app
 * can't change them in between. Returns false if there's no database yet (nothing to back up).
 */
internal fun snapshotDatabase(context: Context): Boolean {
    val database = context.getDatabasePath(DATABASE_NAME)
    val dir = snapshotDir(context)
    dir.deleteRecursively()
    if (!database.exists()) return false
    if (!dir.mkdirs()) throw IOException("Couldn't create $dir")
    try {
        SQLiteDatabase.openDatabase(database.path, null, SQLiteDatabase.OPEN_READWRITE or SQLiteDatabase.ENABLE_WRITE_AHEAD_LOGGING).use { db ->
            // BEGIN IMMEDIATE: the app's writes wait until the copy is done (a local copy, well
            // within SQLite's busy timeout), and the log can't be checkpointed or restarted
            db.beginTransactionNonExclusive()
            try {
                for (name in DATABASE_FILES) {
                    val file = File(database.parentFile, name)
                    if (file.exists()) file.copyTo(File(dir, name))
                }
            } finally {
                db.endTransaction()
            }
        }
    } catch (ex: Exception) {
        dir.deleteRecursively()
        AppLog.w(TAG, "Couldn't copy the database for a backup: ${ex.message}", ex)
        throw IOException("Couldn't copy the database for a backup", ex)
    }
    return true
}

/**
 * Whether [destination] is the database or its write-ahead log where backups made before snapshots
 * kept them (`databases/`). Their `-shm` index isn't restored: SQLite rebuilds it from the log.
 */
internal fun isOldLayoutDatabaseFile(context: Context, destination: File): Boolean {
    val canonical = destination.canonicalFile
    return DATABASE_FILES.any { context.getDatabasePath(it).canonicalFile == canonical }
}

/**
 * Writes the next [size] bytes of the restore stream [data] to [destination], as BackupAgent does
 * for the files the rules include. The stream goes on to the next file, so it isn't closed, and
 * all [size] bytes are read even if writing fails.
 */
internal fun writeRestoredFile(data: ParcelFileDescriptor, size: Long, destination: File) {
    val input = FileInputStream(data.fileDescriptor)
    var out: FileOutputStream? = try {
        destination.parentFile?.mkdirs()
        FileOutputStream(destination)
    } catch (ex: IOException) {
        AppLog.w(TAG, "Couldn't restore ${destination.name}: ${ex.message}", ex)
        null
    }
    val buffer = ByteArray(32 * 1024)
    var left = size
    try {
        while (left > 0) {
            val read = input.read(buffer, 0, minOf(buffer.size.toLong(), left).toInt())
            if (read <= 0) throw IOException("The backup ended $left bytes before the end of ${destination.name}")
            left -= read
            try {
                out?.write(buffer, 0, read)
            } catch (ex: IOException) {
                AppLog.w(TAG, "Couldn't restore ${destination.name}: ${ex.message}", ex)
                out?.close()
                out = null
                destination.delete()
            }
        }
    } finally {
        out?.close()
    }
}

/**
 * Moves a file restored into the snapshot folder to where the database goes (Android clears the
 * app's data before a restore, so nothing has the database open). Anything else (from a backup made
 * before snapshots) stays where it was restored. Returns where the file is now.
 */
internal fun moveRestoredDatabaseFile(context: Context, restored: File): File {
    // canonical: Android names the destination under /data/data, while filesDir is under /data/user/0
    val inSnapshot = restored.parentFile?.canonicalFile == snapshotDir(context).canonicalFile
    if (!inSnapshot || restored.name !in DATABASE_FILES || !restored.isFile) return restored
    val target = context.getDatabasePath(restored.name)
    target.parentFile?.mkdirs()
    target.delete()
    if (!restored.renameTo(target)) {
        AppLog.w(TAG, "Couldn't move the restored ${restored.name} into place")
        return restored
    }
    return target
}

private fun restoredMarker(context: Context) = File(context.noBackupFilesDir, RESTORED_MARKER)

/**
 * Notes that this install's data came from a backup, for [forgetOldInstallIfRestored]
 */
internal fun markRestored(context: Context) {
    try {
        restoredMarker(context).createNewFile()
    } catch (ex: IOException) {
        AppLog.w(TAG, "Couldn't note that a backup was restored: ${ex.message}", ex)
    }
}

/**
 * If a backup was restored since the app last ran, forgets the rows that belonged to the install it
 * came from ([Preference.DEVICE_SPECIFIC]). Call when the app starts, before anything opens the
 * database.
 */
fun forgetOldInstallIfRestored(context: Context) {
    val marker = restoredMarker(context)
    if (!marker.exists()) return
    // anything the restore couldn't move, then the restored, now empty, folder
    snapshotDir(context).listFiles()?.forEach { moveRestoredDatabaseFile(context, it) }
    snapshotDir(context).deleteRecursively()
    forgetDeviceSpecificData(context)
    marker.delete()
}

/**
 * Deletes the [Preference.DEVICE_SPECIFIC] rows from the restored database, if there is one.
 * Returns how many were deleted.
 */
internal fun forgetDeviceSpecificData(context: Context): Int {
    val file = context.getDatabasePath(DATABASE_NAME)
    if (!file.exists()) return 0
    return try {
        SQLiteDatabase.openDatabase(file.path, null, SQLiteDatabase.OPEN_READWRITE or SQLiteDatabase.ENABLE_WRITE_AHEAD_LOGGING).use { db ->
            val names = Preference.DEVICE_SPECIFIC
            db.delete("preferences", "name IN (${names.joinToString { "?" }})", names.toTypedArray())
        }.also { AppLog.i(TAG, "Restored from a backup: forgot $it rows of the old install") }
    } catch (ex: SQLiteException) {
        // the restored database is still usable; the old device ID is only sent to ultimate-guitar.com
        AppLog.w(TAG, "Couldn't forget the old install's rows after a restore: ${ex.message}", ex)
        0
    }
}

private val DATABASE_FILES = listOf(DATABASE_NAME, "$DATABASE_NAME-wal")
private const val SNAPSHOT_DIR = "database-backup"
private const val RESTORED_MARKER = "restored-from-backup"
private const val TAG = "tabslite.BackupAgent"
