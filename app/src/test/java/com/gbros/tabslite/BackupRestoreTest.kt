package com.gbros.tabslite

import android.app.backup.BackupAgent
import android.content.Context
import android.content.ContextWrapper
import android.os.ParcelFileDescriptor
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.gbros.tabslite.data.AppDatabase
import com.gbros.tabslite.data.DATABASE_NAME
import com.gbros.tabslite.data.Preference
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import java.io.File
import java.io.FileInputStream

/**
 * What [TabsLiteBackupAgent] backs up and restores: a snapshot of the database, with the user's
 * playlists and settings, minus the rows that belong to the old install
 */
@RunWith(RobolectricTestRunner::class)
class BackupRestoreTest {
    /** The app context, whose database, snapshot folder and restore marker the tests use */
    private val context = ApplicationProvider.getApplicationContext<Context>()
    /** Where a test keeps the files a backup would hold */
    private val backup = File(context.cacheDir, "test-backup")

    /** Deletes the database, the snapshot, the test backup and any restore marker after each test */
    @After
    fun delete() {
        context.deleteDatabase(DATABASE_NAME)
        snapshotDir(context).deleteRecursively()
        backup.deleteRecursively()
        forgetOldInstallIfRestored(context)
    }

    /** Opens the app's database with its migrations */
    private fun open(): AppDatabase = Room.databaseBuilder(context, AppDatabase::class.java, DATABASE_NAME)
        .addMigrations(*AppDatabase.MIGRATIONS)
        .allowMainThreadQueries()
        .build()

    /** Saves device-specific rows (device ID, pending sign-in email, last active report day) and a theme setting */
    private suspend fun AppDatabase.saveRows() {
        dataAccess().upsert(Preference(Preference.DEVICE_ID, "0123456789abcdef"))
        dataAccess().upsert(Preference(Preference.PENDING_SIGN_IN_EMAIL, "someone@example.com"))
        dataAccess().upsert(Preference(Preference.LAST_ACTIVE_REPORT_DAY, "2026-12-01"))
        dataAccess().upsert(Preference(Preference.APP_THEME, "Dark"))
    }

    /**
     * Restores the snapshot's [files] onto a device the app's data was cleared from, copying each into
     * the snapshot folder here (Robolectric's BackupAgent drops every file) and moving it into place
     */
    private fun restoreSnapshot(files: List<File>) {
        context.deleteDatabase(DATABASE_NAME)
        for (file in files) {
            markRestored(context)
            val restored = file.copyTo(File(snapshotDir(context), file.name), overwrite = true)
            assertEquals(context.getDatabasePath(file.name), moveRestoredDatabaseFile(context, restored))
        }
    }

    /**
     * Restores [files] (content to destination) onto a device the app's data was cleared from, as one
     * stream of every file's bytes in turn through the real [TabsLiteBackupAgent.onRestoreFile]
     */
    private fun restoreThroughAgent(files: List<Pair<File, File>>) {
        val stream = File(backup, "stream")
        stream.parentFile!!.mkdirs()
        stream.outputStream().use { out -> for ((content, _) in files) content.inputStream().use { it.copyTo(out) } }
        context.deleteDatabase(DATABASE_NAME)

        val agent = TabsLiteBackupAgent()
        ContextWrapper::class.java.getDeclaredMethod("attachBaseContext", Context::class.java)
            .apply { isAccessible = true }
            .invoke(agent, context)
        ParcelFileDescriptor.open(stream, ParcelFileDescriptor.MODE_READ_ONLY).use { data ->
            for ((content, destination) in files) {
                agent.onRestoreFile(data, content.length(), destination, BackupAgent.TYPE_FILE, 0b110_000_000, 0)
            }
            // every file's bytes were read, kept or not, so each file started in the right place
            assertEquals(-1, FileInputStream(data.fileDescriptor).read())
        }
    }

    /** Asserts the restored database kept the theme setting and has none of [Preference.DEVICE_SPECIFIC] */
    private suspend fun assertSettingsKeptAndOldInstallForgotten() {
        val database = open()
        try {
            val dataAccess = database.dataAccess()
            for (name in Preference.DEVICE_SPECIFIC) assertNull(name, dataAccess.getPreferenceValue(name))
            assertEquals("Dark", dataAccess.getPreferenceValue(Preference.APP_THEME))
        } finally {
            database.close()
        }
    }

    @Test
    fun aSnapshotTakenWhileTheAppHasTheDatabaseOpenRestoresWithoutTheOldInstallsRows() = runBlocking {
        val running = open()
        running.saveRows() // still in the write-ahead log, since the app keeps the database open
        assertTrue(snapshotDatabase(context))
        snapshotDir(context).copyRecursively(backup) // what the backup holds
        running.dataAccess().upsert(Preference(Preference.APP_THEME, "Light")) // after the snapshot
        running.close()
        snapshotDir(context).deleteRecursively()

        restoreSnapshot(backup.listFiles()!!.toList())
        forgetOldInstallIfRestored(context) // when the app starts

        assertSettingsKeptAndOldInstallForgotten()
    }

    @Test
    fun aBackupMadeBeforeSnapshotsRestoresItsDatabaseAndDropsTheRest() = runBlocking {
        // older versions backed up every file, the database where the app keeps it
        val running = open()
        running.saveRows()
        val databaseFile = context.getDatabasePath(DATABASE_NAME)
        val old = File(backup, "old").apply { mkdirs() }
        for (name in listOf(DATABASE_NAME, "$DATABASE_NAME-wal", "$DATABASE_NAME-shm")) {
            File(databaseFile.parentFile, name).copyTo(File(old, name))
        }
        running.close()
        val firebasePrefs = File(old, "auth.xml").apply { writeText("<map><string name=\"token\">secret</string></map>") }
        val firebasePrefsDestination = File(context.filesDir.parentFile, "shared_prefs/com.google.firebase.auth.api.Store.xml")

        restoreThroughAgent(
            listOf(
                File(old, DATABASE_NAME) to databaseFile,
                File(old, "$DATABASE_NAME-wal") to File(databaseFile.parentFile, "$DATABASE_NAME-wal"),
                File(old, "$DATABASE_NAME-shm") to File(databaseFile.parentFile, "$DATABASE_NAME-shm"),
                firebasePrefs to firebasePrefsDestination,
            ),
        )

        assertFalse("the -shm index is rebuilt, not restored", File(databaseFile.parentFile, "$DATABASE_NAME-shm").exists())
        assertFalse("other files are left to BackupAgent, which drops them", firebasePrefsDestination.exists())
        forgetOldInstallIfRestored(context) // when the app starts
        assertSettingsKeptAndOldInstallForgotten()
    }

    @Test
    fun theOldInstallsRowsAreOnlyForgottenAfterARestore() = runBlocking {
        open().apply { saveRows() }.close()

        forgetOldInstallIfRestored(context)

        val database = open()
        try {
            assertEquals("0123456789abcdef", database.dataAccess().getPreferenceValue(Preference.DEVICE_ID))
        } finally {
            database.close()
        }
    }

    @Test
    fun filesOutsideTheSnapshotAreRestoredWhereTheyCameFrom() {
        val other = File(context.filesDir, "something-else")
        other.writeText("not the database")
        assertEquals(other, moveRestoredDatabaseFile(context, other))
        assertTrue(other.delete())
    }

    @Test
    fun withoutADatabaseThereIsNothingToSnapshotOrForget() {
        context.deleteDatabase(DATABASE_NAME)
        assertFalse(snapshotDatabase(context))
        assertFalse(snapshotDir(context).exists())
        assertEquals(0, forgetDeviceSpecificData(context))
    }
}
