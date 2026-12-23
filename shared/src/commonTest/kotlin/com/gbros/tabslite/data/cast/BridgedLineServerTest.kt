package com.gbros.tabslite.data.cast

import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.collect
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.plus
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/** Tests of [BridgedLineServer] behind a [LanCastReceiverTransport], as the Apple TV app uses it */
@OptIn(ExperimentalCoroutinesApi::class)
class BridgedLineServerTest {
    /** The platform's server, whose phones a test makes connect */
    private class FakeServer : LineServerBridge {
        /** Who gets the connections, or null while stopped */
        var listener: LineServerBridgeListener? = null
        override fun start(listener: LineServerBridgeListener) {
            this.listener = listener
        }

        override fun stop() {
            listener = null
        }
    }

    /** A phone's connection */
    private class FakeLine : LineBridge {
        /** Who gets the lines */
        lateinit var listener: LineBridgeListener

        /** What the TV sent */
        val sent = mutableListOf<String>()

        /** Whether the TV closed it */
        var closed = false
        override fun start(listener: LineBridgeListener) {
            this.listener = listener
        }

        override fun send(line: String): Boolean = sent.add(line)
        override fun close() {
            closed = true
        }
    }

    @Test
    fun carriesLinesBothWaysUntilThePhoneLeaves() = runTest {
        val server = FakeServer()
        val scope = backgroundScope + UnconfinedTestDispatcher(testScheduler)
        val transport = LanCastReceiverTransport(BridgedLineServer(server), scope)
        val commands = mutableListOf<String>()
        scope.launch { transport.incomingCommands.collect { commands += it } }
        scope.launch { transport.senderConnected.collect() }

        val phone = FakeLine()
        server.listener!!.onConnection(phone)
        assertTrue(transport.anySenderConnected.first())
        // more at once than a flow's usual buffer holds
        repeat(200) { phone.listener.onLine("$it") }
        assertEquals(List(200) { "$it" }, commands)
        transport.send("state")
        assertEquals(listOf("state"), phone.sent)

        phone.listener.onClosed()
        assertFalse(transport.anySenderConnected.first())
        assertTrue(phone.closed)

        // and takes the next one
        val next = FakeLine()
        server.listener!!.onConnection(next)
        assertTrue(transport.anySenderConnected.first())
    }
}
