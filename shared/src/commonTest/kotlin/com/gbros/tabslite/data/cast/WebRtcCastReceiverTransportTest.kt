package com.gbros.tabslite.data.cast

import com.gbros.tabslite.testing.FakeCastLaunchSignaling
import com.gbros.tabslite.testing.FakePeerChannelFactory
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.launch
import kotlinx.coroutines.plus
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/** Tests of [WebRtcCastReceiverTransport] */
@OptIn(ExperimentalCoroutinesApi::class)
class WebRtcCastReceiverTransportTest {
    /** Two phones' offers waiting */
    private val signaling = FakeCastLaunchSignaling().apply {
        offers[FIRST] = SessionDescription("offer", "offer-a").encode()
        offers[SECOND] = SessionDescription("offer", "offer-b").encode()
    }

    /** The TV's peer connections */
    private val peers = FakePeerChannelFactory()

    /** The transport under test, in the test's background scope */
    private fun TestScope.transport() = WebRtcCastReceiverTransport(signaling, peers, backgroundScope + UnconfinedTestDispatcher(testScheduler), timeoutMs = 30_000)

    /** The answer the phone [launchId] got */
    private suspend fun answerTo(launchId: String) = SessionDescription.decode(signaling.answers.getValue(launchId).await())

    @Test
    fun answersThePhoneThatLaunchedTheApp() = runTest {
        val transport = transport()
        val received = mutableListOf<String>()
        var connects = 0
        backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) { transport.incomingCommands.toList(received) }
        backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) { transport.senderConnected.collect { connects++ } }

        transport.launchedWith(FIRST)
        assertEquals(SessionDescription("answer", "answer-1"), answerTo(FIRST))
        assertFalse(transport.anySenderConnected.first())

        val peer = peers.made.single()
        peer.opens()
        assertTrue(transport.anySenderConnected.first())
        assertEquals(1, connects)
        peer.tvSends("from the phone")
        transport.send("from the TV")
        assertEquals(listOf("from the phone"), received)
        assertEquals(listOf("from the TV"), peer.sent)

        peer.interrupt()
        assertTrue(transport.anySenderConnected.first())
        peer.tvCloses()
        assertFalse(transport.anySenderConnected.first())
    }

    @Test
    fun theLatestPhoneReplacesTheOneBefore() = runTest {
        val transport = transport()
        transport.launchedWith(FIRST)
        peers.made[0].opens()
        transport.launchedWith(SECOND)
        peers.made[1].opens()
        assertEquals(PeerChannelState.CLOSED, peers.made[0].state.value)
        assertTrue(transport.anySenderConnected.first())
        assertEquals("offer-b", peers.made[1].answeredOffer)
    }

    @Test
    fun ignoresAPayloadThatIsntAnId() = runTest {
        val transport = transport()
        transport.launchedWith("../users/somebody")
        transport.launchedWith("")
        assertTrue(peers.made.isEmpty())
    }

    @Test
    fun givesUpOnAnOfferThatsGoneAndOnAPhoneThatNeverConnects() = runTest {
        val transport = transport()
        transport.launchedWith("f".repeat(32))
        assertEquals(PeerChannelState.CLOSED, peers.made[0].state.value)

        transport.launchedWith(FIRST)
        advanceTimeBy(31_000)
        assertEquals(PeerChannelState.CLOSED, peers.made[1].state.value)
        assertFalse(transport.anySenderConnected.first())
    }

    @Test
    fun closingEndsTheSession() = runTest {
        val transport = transport()
        transport.launchedWith(FIRST)
        peers.made.single().opens()
        transport.close()
        assertEquals(PeerChannelState.CLOSED, peers.made.single().state.value)
        assertFalse(transport.anySenderConnected.first())
    }

    private companion object {
        /** The first phone's launch ID */
        const val FIRST = "0123456789abcdef0123456789abcdef"

        /** The second phone's launch ID */
        const val SECOND = "fedcba9876543210fedcba9876543210"
    }
}
