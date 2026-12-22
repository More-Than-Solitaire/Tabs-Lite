package com.gbros.tabslite

import platform.Foundation.NSUserDefaults
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

/** Where the Apple TV app keeps the copy of the user's data */
class UserDefaultsBackupStorageTest {
    /** The key only this test uses */
    private val key = "databaseBackupTest"

    @AfterTest
    fun forget() = NSUserDefaults.standardUserDefaults.removeObjectForKey(key)

    @Test
    fun keepsTheLastText() {
        val storage = UserDefaultsBackupStorage(key)
        assertNull(storage.read())
        storage.write("one")
        storage.write("""{"playlists":[]}""")
        assertEquals("""{"playlists":[]}""", UserDefaultsBackupStorage(key).read())
    }
}
