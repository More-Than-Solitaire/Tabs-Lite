package com.gbros.tabslite

import android.content.Context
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

/**
 * What [TabsLiteBackupAgent] backs up and restores: a snapshot of the database, with the user's
 * playlists and settings, minus the rows that belong to the old install
 */
@RunWith(RobolectricTestRunner::class)
class BackupRestoreTest {
    private val context = ApplicationProvider.getApplicationContext<Context>()
    private val backup = File(context.cacheDir, "test-backup")

    @After
    fun delete() {
        context.deleteDatabase(DATABASE_NAME)
        snapshotDir(context).deleteRecursively()
        backup.deleteRecursively()
        forgetOldInstallIfRestored(context)
    }

    private fun open(): AppDatabase = Room.databaseBuilder(context, AppDatabase::class.java, DATABASE_NAME)
        .addMigrations(*AppDatabase.MIGRATIONS)
        .allowMainThreadQueries()
        .build()

    private suspend fun AppDatabase.saveRows() {
        dataAccess().upsert(Preference(Preference.DEVICE_ID, "0123456789abcdef"))
        dataAccess().upsert(Preference(Preference.PENDING_SIGN_IN_EMAIL, "someone@example.com"))
        dataAccess().upsert(Preference(Preference.LAST_ACTIVE_REPORT_DAY, "2026-12-01"))
        dataAccess().upsert(Preference(Preference.APP_THEME, "Dark"))
    }

    /**
     * What a restore does with each file in the backup ([TabsLiteBackupAgent.onRestoreFile]), on a
     * device the app's data was cleared from
     */
    private fun restore(files: List<File>) {
        context.deleteDatabase(DATABASE_NAME)
        for (file in files) {
            markRestored(context)
            val restored = file.copyTo(File(snapshotDir(context), file.name), overwrite = true)
            assertEquals(context.getDatabasePath(file.name), moveRestoredDatabaseFile(context, restored))
        }
    }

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

        restore(backup.listFiles()!!.toList())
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
