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
import org.junit.Assert.assertNull
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

/**
 * What [TabsLiteBackupAgent] does once a backup is restored: the user's settings stay, and the rows
 * that belong to the old install go
 */
@RunWith(RobolectricTestRunner::class)
class BackupRestoreTest {
    private val context = ApplicationProvider.getApplicationContext<Context>()

    @After
    fun delete() {
        context.deleteDatabase(DATABASE_NAME)
    }

    private fun open(): AppDatabase = Room.databaseBuilder(context, AppDatabase::class.java, DATABASE_NAME)
        .addMigrations(*AppDatabase.MIGRATIONS)
        .allowMainThreadQueries()
        .build()

    @Test
    fun restoreForgetsTheOldInstallsRowsAndKeepsSettings() = runBlocking {
        open().apply {
            dataAccess().upsert(Preference(Preference.DEVICE_ID, "0123456789abcdef"))
            dataAccess().upsert(Preference(Preference.PENDING_SIGN_IN_EMAIL, "someone@example.com"))
            dataAccess().upsert(Preference(Preference.LAST_ACTIVE_REPORT_DAY, "2026-12-01"))
            dataAccess().upsert(Preference(Preference.APP_THEME, "Dark"))
        }.close()

        assertEquals(3, forgetDeviceSpecificData(context))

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
    fun restoreWithoutADatabaseDoesNothing() {
        context.deleteDatabase(DATABASE_NAME)
        assertEquals(0, forgetDeviceSpecificData(context))
    }
}
