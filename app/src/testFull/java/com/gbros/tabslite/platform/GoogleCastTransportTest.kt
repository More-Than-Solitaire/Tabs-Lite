package com.gbros.tabslite.platform

import android.content.Context
import android.os.Looper
import androidx.test.core.app.ApplicationProvider
import com.gbros.tabslite.data.cast.CastConnection
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf

/** Tests of [GoogleCastTransport] without Google Play services, so no session ever starts */
@RunWith(RobolectricTestRunner::class)
class GoogleCastTransportTest {
    @Test
    fun disconnectingForgetsAFailedStart() = runBlocking {
        val transport = GoogleCastTransport(ApplicationProvider.getApplicationContext<Context>())
        transport.connect("a TV that's gone")
        assertTrue(transport.connection.value is CastConnection.Failed)

        transport.disconnect()
        shadowOf(Looper.getMainLooper()).idle()

        assertEquals(CastConnection.Disconnected, transport.connection.value)
    }
}
