package com.gbros.tabslite.scenarios

import com.gbros.tabslite.R
import com.gbros.tabslite.testing.TestApp
import com.gbros.tabslite.ui.home.StorageStatus
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

/**
 * When the device storage is full, the home screen warns that nothing is saved
 */
@RunWith(RobolectricTestRunner::class)
class StorageFullTest {
    @get:Rule
    val app = TestApp()

    private class FakeStorage(var full: Boolean) : StorageStatus {
        override val startedFull = true
        var restarted = false
        override fun isFull() = full
        override fun restartApp() {
            restarted = true
        }
    }

    @Test
    fun homeWarnsThatChangesArentSaved() = app.scenario {
        assertTrue(newHome(FakeStorage(full = true)).state.shown().storageFull)
        assertFalse(newHome().state.shown().storageFull)
    }

    @Test
    fun tryAgainSaysWhenStorageIsStillFull() = app.scenario {
        val storage = FakeStorage(full = true)
        val home = newHome(storage)

        home.tapStorageFullTryAgain()

        assertEquals(R.string.message_storage_still_full, home.state.shown().userMessage?.messageStringRef)
        assertFalse(storage.restarted)
    }

    @Test
    fun tryAgainRestartsOnceSpaceIsFreed() = app.scenario {
        val storage = FakeStorage(full = true)
        val home = newHome(storage)

        storage.full = false
        home.tapStorageFullTryAgain()

        assertTrue(storage.restarted)
    }
}
