package com.gbros.tabslite.platform

import android.content.Context
import android.content.pm.PackageManager
import androidx.test.core.app.ApplicationProvider
import com.gbros.tabslite.Edition
import com.gbros.tabslite.data.NoAccountAuth
import com.gbros.tabslite.data.NoEntitlements
import com.gbros.tabslite.data.proxy.ProxyRemotePlaylistStore
import com.gbros.tabslite.data.proxy.ProxyTabsBackend
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

/**
 * The foss flavor is built without accounts, and reads through tabslite.com's API
 */
@RunWith(RobolectricTestRunner::class)
class FossEditionServicesTest {
    /** The app context, for the account services and the manifest */
    private val context: Context = ApplicationProvider.getApplicationContext()

    @Test
    fun readsPublicDataThroughTheProxyWithoutAccounts() {
        assertEquals(Edition.FOSS, EditionServices.edition)
        assertTrue(EditionServices.backend is ProxyTabsBackend)
        assertTrue(EditionServices.remotePlaylists() is ProxyRemotePlaylistStore)
        assertSame(NoAccountAuth, EditionServices.auth(context))
        assertSame(NoEntitlements, EditionServices.entitlements())
    }

    @Test
    fun theManifestHasNoSentrySettings() {
        @Suppress("DEPRECATION")
        val metaData = context.packageManager.getApplicationInfo(context.packageName, PackageManager.GET_META_DATA).metaData
        assertFalse(metaData?.keySet().orEmpty().any { it.startsWith("io.sentry") })
    }
}
