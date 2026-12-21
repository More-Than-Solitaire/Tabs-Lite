package com.gbros.tabslite.data.cast

import com.gbros.tabslite.testing.FakeCastSignaling
import com.gbros.tabslite.testing.FakeCastTransport
import com.gbros.tabslite.testing.FakePeerChannelFactory
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.plus
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** Tests of [CompositeCastTransport] */
@OptIn(ExperimentalCoroutinesApi::class)
class CompositeCastTransportTest {
    /** Google Cast, finding the living room TV */
    private val googleCast = FakeCastTransport("Living room TV").apply {
        foundDevices.value = listOf(CastDevice("cast-1", "Living room TV", CastDeviceKind.GOOGLE_CAST))
    }

    /** The peers of [web] */
    private val peers = FakePeerChannelFactory()

    /** Casting to TV browsers, one showing ABC234 */
    private fun TestScope.web() = WebRtcCastTransport(FakeCastSignaling("ABC234"), peers, backgroundScope + UnconfinedTestDispatcher(testScheduler))

    /** Both kinds behind one transport */
    private fun TestScope.composite(web: CastTransport = web()) =
        CompositeCastTransport(listOf(googleCast, web), backgroundScope + UnconfinedTestDispatcher(testScheduler))

    @Test
    fun listsEveryKindsDevicesAndConnectsWithCodes() = runTest {
        val transport = composite()
        assertEquals(listOf("cast-1"), transport.devices.value.map { it.id })
        assertTrue(transport.connectsWithCode)
    }

    @Test
    fun aDeviceConnectsThroughItsOwnKind() = runTest {
        val transport = composite()
        transport.connect("cast-1")
        advanceUntilIdle()
        assertEquals("cast-1", googleCast.connectedTo)
        assertEquals(CastConnection.Connected("Living room TV"), transport.connection.value)
        transport.send("hi")
        assertEquals(listOf("hi"), googleCast.sent)
    }

    @Test
    fun aCodeConnectsToATvBrowserAndEndsGoogleCast() = runTest {
        val transport = composite()
        transport.connect("cast-1")
        advanceUntilIdle()
        transport.connectWithCode("ABC234")
        advanceUntilIdle()
        assertEquals(CastConnection.Connected("TV", CastDeviceKind.TV_BROWSER), transport.connection.value)
        transport.send("hi")
        assertEquals(emptyList(), googleCast.sent)
        assertEquals(listOf("hi"), peers.made.single().sent)
    }

    @Test
    fun aFailedCodeIsForgottenOncePickingAnotherTv() = runTest {
        val web = web()
        val transport = composite(web)
        transport.connectWithCode("ZZZ999")
        advanceUntilIdle()
        assertTrue(transport.connection.value is CastConnection.Failed)
        transport.connect("cast-1")
        googleCast.tvDisconnects()
        advanceUntilIdle()
        assertEquals(CastConnection.Disconnected, web.connection.value)
        assertEquals(CastConnection.Disconnected, transport.connection.value)
    }

    @Test
    fun anUnknownDeviceConnectsNothing() = runTest {
        val transport = composite()
        transport.connect("nope")
        advanceUntilIdle()
        assertNull(googleCast.connectedTo)
        assertEquals(CastConnection.Disconnected, transport.connection.value)
    }
}
