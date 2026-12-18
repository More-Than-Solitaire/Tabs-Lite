package com.gbros.tabslite.platform

import android.content.Context
import android.content.pm.PackageManager
import androidx.test.core.app.ApplicationProvider
import com.gbros.tabslite.Edition
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

/**
 * The full flavor is built with Firestore, accounts and Sentry
 */
@RunWith(RobolectricTestRunner::class)
class FullEditionServicesTest {
    /** The app context, whose manifest the test reads */
    private val context: Context = ApplicationProvider.getApplicationContext()

    @Test
    fun isTheFullEdition() {
        assertEquals(Edition.FULL, EditionServices.edition)
    }

    @Test
    fun theManifestStartsSentryByHand() {
        @Suppress("DEPRECATION")
        val metaData = context.packageManager.getApplicationInfo(context.packageName, PackageManager.GET_META_DATA).metaData
        assertEquals(false, metaData.getBoolean("io.sentry.auto-init", true))
    }
}
