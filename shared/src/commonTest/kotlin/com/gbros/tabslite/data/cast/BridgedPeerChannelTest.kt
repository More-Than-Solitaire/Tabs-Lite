package com.gbros.tabslite.data.cast

import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.async
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.currentTime
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/** Tests of [BridgedPeerChannel] */
@OptIn(ExperimentalCoroutinesApi::class)
class BridgedPeerChannelTest {
    /** A connection the tests report for, whose steps succeed at once unless [error] is set */
    private class FakeBridge : PeerConnectionBridge {
        /** The listener [start] was given */
        lateinit var listener: PeerConnectionListener
        /** What the steps fail with, or null */
        var error: String? = null
        /** What [localSdp] returns */
        var sdp = "offer"
        /** The answer applied, or null */
        var answer: String? = null
        /** Each message sent, in order */
        val sent = mutableListOf<String>()
        /** Whether [close] was called */
        var closed = false

        override fun start(listener: PeerConnectionListener) {
            this.listener = listener
        }

        override fun createOffer(callback: PeerConnectionCallback) = finish(callback)
        override fun localSdp(): String = sdp

        override fun acceptAnswer(sdp: String, callback: PeerConnectionCallback) {
            answer = sdp
            finish(callback)
        }

        override fun send(text: String): Boolean = sent.add(text)

        override fun close() {
            closed = true
        }

        /** Tells [callback] the step's outcome */
        private fun finish(callback: PeerConnectionCallback) = error?.let(callback::onError) ?: callback.onDone()
    }

    /** The fake connection under [channel] */
    private val bridge = FakeBridge()
    /** The [BridgedPeerChannel] under test */
    private val channel = BridgedPeerChannel(bridge)

    @Test
    fun theOfferHasTheCandidatesFoundMeanwhile() = runTest {
        val offer = async(UnconfinedTestDispatcher(testScheduler)) { channel.createOffer() }
        assertFalse(offer.isCompleted)
        bridge.sdp = "offer with candidates"
        bridge.listener.onGathered()
        assertEquals("offer with candidates", offer.await())
        assertEquals(0, currentTime)
    }

    @Test
    fun theOfferDoesNotWaitForeverForCandidates() = runTest {
        assertEquals("offer", channel.createOffer())
        assertEquals(2_000, currentTime)
    }

    @Test
    fun aFailedStepThrows() = runTest {
        bridge.error = "no network"
        assertFailsWith<IllegalStateException> { channel.createOffer() }
        assertFailsWith<IllegalStateException> { channel.acceptAnswer("answer") }
    }

    @Test
    fun followsTheConnection() {
        bridge.listener.onLinkUp()
        assertEquals(PeerChannelState.CONNECTING, channel.state.value)
        bridge.listener.onChannelOpen()
        assertEquals(PeerChannelState.OPEN, channel.state.value)
        bridge.listener.onInterrupted()
        assertEquals(PeerChannelState.INTERRUPTED, channel.state.value)
        bridge.listener.onLinkUp()
        assertEquals(PeerChannelState.OPEN, channel.state.value)
        bridge.listener.onClosed()
        bridge.listener.onLinkUp()
        assertEquals(PeerChannelState.CLOSED, channel.state.value)
    }

    @Test
    fun carriesMessagesBothWaysWhileOpen() = runTest {
        val received = mutableListOf<String>()
        backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) { channel.incoming.toList(received) }
        assertFalse(channel.send("too early"))
        channel.acceptAnswer("answer")
        assertEquals("answer", bridge.answer)
        bridge.listener.onChannelOpen()
        assertTrue(channel.send("from the phone"))
        bridge.listener.onMessage("from the TV")
        assertEquals(listOf("from the phone"), bridge.sent)
        assertEquals(listOf("from the TV"), received)
    }

    @Test
    fun closingClosesTheConnection() {
        bridge.listener.onChannelOpen()
        channel.close()
        assertTrue(bridge.closed)
        assertEquals(PeerChannelState.CLOSED, channel.state.value)
        assertFalse(channel.send("too late"))
    }
}
