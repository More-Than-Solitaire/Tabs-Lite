package com.gbros.tabslite.data.cast

import com.gbros.tabslite.testing.FakeCastSignaling
import com.gbros.tabslite.testing.FakePeerChannelFactory
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.launch
import kotlinx.coroutines.plus
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/** Tests of [WebRtcCastTransport] */
@OptIn(ExperimentalCoroutinesApi::class)
class WebRtcCastTransportTest {
    /** One TV page, showing ABC234 */
    private val signaling = FakeCastSignaling("ABC234")

    /** The peer connections the transport makes */
    private val peers = FakePeerChannelFactory()

    /** The transport under test, in the test's background scope, giving the TV 30 s */
    private fun TestScope.transport(factory: FakePeerChannelFactory = peers) =
        WebRtcCastTransport(signaling, factory, backgroundScope + UnconfinedTestDispatcher(testScheduler), timeoutMs = 30_000)

    @Test
    fun connectsWithTheCodeTyped() = runTest {
        val transport = transport()
        transport.connectWithCode(" abc-234 ")
        advanceUntilIdle()
        assertEquals(CastConnection.Connected("TV", CastDeviceKind.TV_BROWSER), transport.connection.value)
        assertEquals(SessionDescription("offer", "offer-1"), signaling.offers["ABC234"])
        assertEquals("answer-to-offer-1", peers.made.single().answer)
    }

    @Test
    fun anUnknownCodeFails() = runTest {
        val transport = transport()
        transport.connectWithCode("ZZZ999")
        advanceUntilIdle()
        val failed = transport.connection.value as CastConnection.Failed
        assertEquals(CastFailure.CODE_NOT_FOUND, failed.reason)
        assertEquals(PeerChannelState.CLOSED, peers.made.single().state.value)
    }

    @Test
    fun somethingThatIsNotACodeFailsWithoutAsking() = runTest {
        val transport = transport()
        transport.connectWithCode("I0L")
        advanceUntilIdle()
        assertEquals(CastFailure.CODE_NOT_FOUND, (transport.connection.value as CastConnection.Failed).reason)
        assertTrue(peers.made.isEmpty())
    }

    @Test
    fun aTvThatNeverAnswersTimesOut() = runTest {
        signaling.holdAnswers = true
        val transport = transport()
        transport.connectWithCode("ABC234")
        advanceTimeBy(29_000)
        assertEquals(CastConnection.Connecting("TV"), transport.connection.value)
        advanceTimeBy(2_000)
        assertEquals(CastFailure.TIMED_OUT, (transport.connection.value as CastConnection.Failed).reason)
    }

    @Test
    fun aChannelThatNeverOpensTimesOut() = runTest {
        val transport = transport(FakePeerChannelFactory(openOnAnswer = false))
        transport.connectWithCode("ABC234")
        advanceTimeBy(31_000)
        assertEquals(CastFailure.TIMED_OUT, (transport.connection.value as CastConnection.Failed).reason)
    }

    @Test
    fun carriesMessagesBothWays() = runTest {
        val transport = transport()
        val received = mutableListOf<String>()
        backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) { transport.incoming.toList(received) }
        transport.connectWithCode("ABC234")
        advanceUntilIdle()
        transport.send("hello TV")
        peers.made.single().tvSends("hello phone")
        assertEquals(listOf("hello TV"), peers.made.single().sent)
        assertEquals(listOf("hello phone"), received)
    }

    @Test
    fun followsTheNetwork() = runTest {
        val transport = transport()
        transport.connectWithCode("ABC234")
        advanceUntilIdle()
        val peer = peers.made.single()
        peer.interrupt()
        assertEquals(CastConnection.Reconnecting("TV"), transport.connection.value)
        peer.resume()
        assertEquals(CastConnection.Connected("TV", CastDeviceKind.TV_BROWSER), transport.connection.value)
        peer.tvCloses()
        advanceUntilIdle()
        assertEquals(CastConnection.Disconnected, transport.connection.value)
        assertTrue(peer.closedHere)
    }

    @Test
    fun disconnectingClosesTheChannel() = runTest {
        val transport = transport()
        transport.connectWithCode("ABC234")
        advanceUntilIdle()
        transport.disconnect()
        assertEquals(CastConnection.Disconnected, transport.connection.value)
        assertEquals(PeerChannelState.CLOSED, peers.made.single().state.value)
    }

    @Test
    fun aNewCodeReplacesTheSession() = runTest {
        signaling.codes += "XYZ789"
        val transport = transport()
        transport.connectWithCode("ABC234")
        advanceUntilIdle()
        transport.connectWithCode("XYZ789")
        advanceUntilIdle()
        assertEquals(PeerChannelState.CLOSED, peers.made[0].state.value)
        assertEquals(PeerChannelState.OPEN, peers.made[1].state.value)
        assertEquals(CastConnection.Connected("TV", CastDeviceKind.TV_BROWSER), transport.connection.value)
    }
}
