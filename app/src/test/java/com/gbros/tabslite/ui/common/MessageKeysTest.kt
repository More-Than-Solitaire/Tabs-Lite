package com.gbros.tabslite.ui.common

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import com.gbros.tabslite.data.tuner.TuningName
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

/**
 * Each message's and tuning name's key is the name of the string resource Android shows for it, so other platforms
 * can look up the same text by name
 */
@RunWith(RobolectricTestRunner::class)
class MessageKeysTest {
    /** The app's resources, whose string names the keys must match */
    private val resources = ApplicationProvider.getApplicationContext<Context>().resources

    @Test
    fun messageKeysAreTheirStringResourceNames() {
        for (message in Message.entries) {
            assertEquals(message.name, message.key, resources.getResourceEntryName(message.stringRes()))
        }
    }

    @Test
    fun tuningNameKeysAreTheirStringResourceNames() {
        for (name in TuningName.entries) {
            assertEquals(name.name, name.key, resources.getResourceEntryName(name.nameRes))
        }
    }
}
