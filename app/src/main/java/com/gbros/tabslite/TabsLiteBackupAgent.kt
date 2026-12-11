package com.gbros.tabslite

import android.app.backup.BackupAgent
import android.app.backup.BackupDataInput
import android.app.backup.BackupDataOutput
import android.content.Context
import android.database.sqlite.SQLiteDatabase
import android.database.sqlite.SQLiteException
import android.os.ParcelFileDescriptor
import com.gbros.tabslite.data.DATABASE_NAME
import com.gbros.tabslite.data.Preference
import com.gbros.tabslite.utilities.AppLog

/**
 * Auto Backup for the app (`fullBackupOnly`, so Android backs up and restores the files that
 * `res/xml/data_extraction_rules.xml` and `backup_rules.xml` include, just the database). This
 * only adds [onRestoreFinished], which forgets the rows that belong to the install the backup came
 * from ([Preference.DEVICE_SPECIFIC]).
 *
 * Android runs it in a restricted process without [TabsLiteApplication], before the app starts.
 */
class TabsLiteBackupAgent : BackupAgent() {
    // key/value backup isn't used (fullBackupOnly)
    override fun onBackup(oldState: ParcelFileDescriptor?, data: BackupDataOutput?, newState: ParcelFileDescriptor?) = Unit

    override fun onRestore(data: BackupDataInput?, appVersionCode: Int, newState: ParcelFileDescriptor?) = Unit

    override fun onRestoreFinished() {
        super.onRestoreFinished()
        forgetDeviceSpecificData(this)
    }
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

private const val TAG = "tabslite.BackupAgent"
